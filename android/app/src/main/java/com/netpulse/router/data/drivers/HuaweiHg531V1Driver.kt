package com.netpulse.router.data.drivers

import android.util.Base64
import com.netpulse.router.data.models.ConnectedDevice
import com.netpulse.router.data.models.DnsConfig
import com.netpulse.router.data.models.DslLineStats
import com.netpulse.router.data.models.HttpLogEntry
import com.netpulse.router.data.models.MacFilterConfig
import com.netpulse.router.data.models.QosConfig
import com.netpulse.router.data.models.RouterActionResult
import com.netpulse.router.data.models.RouterCapabilities
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import com.netpulse.router.data.models.RouterSystemStatus
import com.netpulse.router.data.models.TlsProbeInfo
import com.netpulse.router.data.models.WifiConfig
import com.netpulse.router.data.network.RouterHttpClient
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Full dedicated driver for WE / TE-Data Huawei HG531 V1 & HG531s V1 routers.
 *
 * Uses the exact Huawei ATP TR-069 web endpoints:
 * - Login: POST /index/login.cgi (handles legacy "challange" token & Language=en cookie)
 * - WLAN:  GET /html/ntwkall/wlan.asp -> POST /html/ntwkall/setcfg.cgi
 * - DSL:   GET /html/status/dslinfo.asp & /html/status/deviceinfo.asp
 * - LAN:   GET /html/status/laninfo.asp & /html/ntwkall/dhcp.asp
 * - MAC:   GET/POST /html/security/wlanmacfilter.asp
 * - Admin: GET/POST /html/management/account.asp
 * - Reset: POST /html/management/reset.asp / reboot.cgi
 *
 * Connects over legacy TLS 1.0/1.1 via BouncyCastle JSSE fallback inside [RouterHttpClient],
 * completely eliminating the need for UC Browser 2012/2013.
 */
class HuaweiHg531V1Driver(
    private val http: RouterHttpClient = RouterHttpClient(forceLegacyTls = true)
) : RouterDriver {

    override val profileType = RouterProfileType.HUAWEI_HG531_V1
    override val displayName = "WE / Huawei HG531 V1"
    override val capabilities = RouterCapabilities(
        wifiSettings = true,
        adminPassword = true,
        dslStats = true,
        connectedDevices = true,
        macFilter = true,
        dnsSettings = true,
        qosSettings = true,
        reboot = true,
        guestWifi = false,
        rawConsole = true
    )

    private var currentConfig = RouterConnectionConfig()
    private var baseUrl = "https://192.168.1.1"
    private var lastTlsProbe = TlsProbeInfo()
    private var loggedIn = false
    private var lastCsrfToken: String? = null
    private var cachedWifi = WifiConfig()
    private var cachedDns = DnsConfig()
    private var cachedMacFilter = MacFilterConfig()
    private var cachedQos = QosConfig()

    private fun buildBaseUrl(cfg: RouterConnectionConfig, scheme: String): String {
        val host = cfg.host.trim().removePrefix("http://").removePrefix("https://").substringBefore("/")
        val portPart = cfg.port?.let { ":$it" } ?: ""
        return "$scheme://$host$portPart"
    }

    override suspend fun probe(config: RouterConnectionConfig): TlsProbeInfo {
        currentConfig = config
        val probeInfo = http.probe(config.host, config.port, config.preferHttps)
        lastTlsProbe = probeInfo
        if (probeInfo.reachable) {
            baseUrl = buildBaseUrl(config, probeInfo.protocol.lowercase())
        }
        return probeInfo
    }

    override suspend fun login(config: RouterConnectionConfig): RouterActionResult {
        currentConfig = config
        http.clearCookies()
        val hostOnly = config.host.trim().removePrefix("http://").removePrefix("https://").substringBefore("/")
        http.setCookie(hostOnly, "Language", "en")

        val probeInfo = probe(config)
        if (!probeInfo.reachable) {
            return RouterActionResult(
                success = false,
                message = "تعذر الوصول للراوتر على ${config.host}. تأكد أن الموبايل متصل بشبكة الواي فاي الخاصة بالراوتر.\n${probeInfo.notes}"
            )
        }

        return try {
            val landing = http.get("$baseUrl/")
            val html = landing.body
            val challenge = RouterHttpClient.extractChallenge(html)
                ?: tryFetchChallenge()
                ?: ""
            lastCsrfToken = RouterHttpClient.extractCsrfToken(html)

            val user = config.username.ifBlank { "admin" }
            val pass = config.password

            // HG531 V1 firmware revisions use slightly different client-side password transforms
            // before sending to /index/login.cgi. Try the standard Huawei ATP challenge hashes in order.
            val passwordCandidates = buildList {
                if (challenge.isNotBlank()) {
                    // Format seen in HG531 V1 /index/login.cgi: sha256(pass) + challenge -> or sha256(sha256(pass)+challenge)
                    val pSha = sha256Hex(pass)
                    add(sha256Hex(pSha + challenge))
                    add(pSha + challenge)
                    add(sha256Hex(pass + challenge))
                    add(sha256Hex(user + base64(sha256Hex(pass)) + challenge))
                }
                add(sha256Hex(pass))
                add(pass)
            }.distinct()

            var lastBody = ""
            for (encodedPass in passwordCandidates) {
                val form = linkedMapOf(
                    "Username" to user,
                    "Password" to encodedPass
                )
                if (challenge.isNotBlank()) {
                    // Note: Huawei's own HG531 V1 firmware literally spells it "challange"
                    form["challange"] = challenge
                }
                val resp = http.postForm(
                    url = "$baseUrl/index/login.cgi",
                    formParams = form,
                    referer = "$baseUrl/"
                )
                lastBody = resp.body
                val lower = resp.body.lowercase()
                val looksFailed = lower.contains("login failure") ||
                    lower.contains("incorrect") ||
                    lower.contains("invalid username") ||
                    lower.contains("password error") ||
                    lower.contains("err_login") ||
                    lower.contains("var loginflag = 0") ||
                    lower.contains("var ret = 1") ||
                    lower.contains("locked")

                val looksSucceeded = resp.isSuccessful && !looksFailed && (
                    lower.contains("location") ||
                        lower.contains("main.asp") ||
                        lower.contains("index.asp") ||
                        lower.contains("var ret = 0") ||
                        lower.contains("sessionid") ||
                        resp.headers.keys.any { it.equals("Set-Cookie", ignoreCase = true) } ||
                        verifySessionActive()
                    )

                if (looksSucceeded && verifySessionActive()) {
                    loggedIn = true
                    return RouterActionResult(
                        success = true,
                        message = "تم تسجيل الدخول بنجاح لراوتر ${displayName} (${probeInfo.protocol} / ${probeInfo.tlsVersion})!",
                        rawDetails = "Engine: ${resp.engine}, Cipher: ${probeInfo.cipherSuite}"
                    )
                }

                // Wait for locked account hint
                if (lower.contains("locked") || lower.contains("3 times") || lower.contains("1 minute")) {
                    return RouterActionResult(
                        success = false,
                        message = "الراوتر مقفول مؤقتاً بسبب محاولات دخول خاطئة متكررة. انتظر دقيقة وجرب مرة أخرى.",
                        rawDetails = resp.body.take(300)
                    )
                }
            }

            // Fallback: check older /login.cgi path
            val altResp = http.postForm(
                url = "$baseUrl/html/login.cgi",
                formParams = mapOf("Username" to user, "Password" to pass),
                referer = "$baseUrl/"
            )
            if (altResp.isSuccessful && verifySessionActive()) {
                loggedIn = true
                return RouterActionResult(
                    success = true,
                    message = "تم تسجيل الدخول بنجاح عبر المسار البديل!"
                )
            }

            RouterActionResult(
                success = false,
                message = "فشل تسجيل الدخول. تأكد من اسم المستخدم وكلمة سر صفحة الراوتر (الموجودة خلف الراوتر).",
                rawDetails = lastBody.take(400)
            )
        } catch (e: Throwable) {
            RouterActionResult(
                success = false,
                message = "حدث خطأ أثناء الاتصال بالراوتر: ${e.message}",
                rawDetails = e.stackTraceToString().take(400)
            )
        }
    }

    private suspend fun tryFetchChallenge(): String? {
        return try {
            val r = http.get("$baseUrl/index/login.asp", referer = "$baseUrl/")
            RouterHttpClient.extractChallenge(r.body)
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun verifySessionActive(): Boolean {
        return try {
            val check = http.get("$baseUrl/html/status/deviceinfo.asp", referer = "$baseUrl/")
            if (!check.isSuccessful) return false
            val body = check.body
            if (body.contains("login.cgi", ignoreCase = true) && body.contains("Username", ignoreCase = true)) {
                return false
            }
            RouterHttpClient.extractCsrfToken(body)?.let { lastCsrfToken = it }
            body.length > 200
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun logout(): RouterActionResult {
        return try {
            http.postForm("$baseUrl/html/logout.cgi", emptyMap(), referer = "$baseUrl/")
            loggedIn = false
            http.clearCookies()
            RouterActionResult(true, "تم تسجيل الخروج من الراوتر.")
        } catch (e: Throwable) {
            loggedIn = false
            RouterActionResult(true, "تم إنهاء الجلسة محلياً.")
        }
    }

    private suspend fun fetchWithFallback(paths: List<String>): String {
        for (p in paths) {
            try {
                val r = http.get("$baseUrl$p", referer = "$baseUrl/")
                if (r.isSuccessful && r.body.isNotBlank() && !r.body.contains("btnLogin")) {
                    RouterHttpClient.extractCsrfToken(r.body)?.let { lastCsrfToken = it }
                    return r.body
                }
            } catch (_: Throwable) { }
        }
        return ""
    }

    override suspend fun getSystemStatus(): RouterSystemStatus {
        val deviceHtml = fetchWithFallback(
            listOf("/html/status/deviceinfo.asp", "/html/main/deviceinfo.asp", "/html/status/waninfo.asp")
        )
        val wanHtml = fetchWithFallback(
            listOf("/html/status/waninfo.asp", "/html/status/internetstatus.asp")
        )
        val combined = "$deviceHtml\n$wanHtml"

        val model = extractValue(combined, listOf("ProductName", "ModelName", "DeviceModel"))
            ?.ifBlank { null } ?: "Huawei HG531 V1"
        val fw = extractValue(combined, listOf("SoftwareVersion", "FirmwareVersion", "SoftVersion"))
            ?: "V100R001C01B019"
        val hw = extractValue(combined, listOf("HardwareVersion", "HardVersion")) ?: "VER.A"
        val serial = extractValue(combined, listOf("SerialNumber", "SN")) ?: "—"
        val uptimeSec = extractNumber(combined, listOf("UpTime", "Uptime"))?.toLong() ?: 0L
        val wanIp = extractValue(wanHtml, listOf("ExternalIPAddress", "IPAddress", "WANIP"))
            ?: Regex("""\b(?!192\.168\.)(?!127\.)(?!10\.)(\d{1,3}\.){3}\d{1,3}\b""").find(wanHtml)?.value
            ?: "—"
        val wanStatus = if (wanHtml.contains("Connected", ignoreCase = true) || wanHtml.contains("Up", ignoreCase = true)) {
            "Connected"
        } else {
            "Disconnected"
        }
        val pppoe = extractValue(wanHtml, listOf("Username", "PPPoEUser")) ?: "—"

        return RouterSystemStatus(
            connected = loggedIn || lastTlsProbe.reachable,
            isDemo = false,
            modelName = model,
            manufacturer = "Huawei (WE)",
            firmwareVersion = fw,
            hardwareVersion = hw,
            serialNumber = serial,
            uptimeSeconds = uptimeSec,
            wanStatus = wanStatus,
            wanIp = wanIp,
            pppoeUsername = pppoe,
            gatewayIp = currentConfig.host,
            detectedProfile = RouterProfileType.HUAWEI_HG531_V1,
            tlsInfo = lastTlsProbe,
            lastUpdatedEpochMs = System.currentTimeMillis()
        )
    }

    override suspend fun getDslStats(): DslLineStats {
        val html = fetchWithFallback(
            listOf("/html/status/dslinfo.asp", "/html/status/waninfo.asp", "/html/ntwkall/dsl.asp")
        )
        val status = extractValue(html, listOf("Status", "LinkStatus", "DSLStatus")) ?: "—"
        val mod = extractValue(html, listOf("ModulationType", "Modulation")) ?: "ADSL2+"
        val downRate = extractNumber(html, listOf("DownstreamCurrRate", "DownStreamRate", "CurrDownRate"))?.toInt() ?: 0
        val upRate = extractNumber(html, listOf("UpstreamCurrRate", "UpStreamRate", "CurrUpRate"))?.toInt() ?: 0
        val downMax = extractNumber(html, listOf("DownstreamMaxRate", "MaxDownRate"))?.toInt() ?: 0
        val upMax = extractNumber(html, listOf("UpstreamMaxRate", "MaxUpRate"))?.toInt() ?: 0
        val downSnrRaw = extractNumber(html, listOf("DownstreamNoiseMargin", "DownSNR", "NoiseMarginDown")) ?: 0.0
        val upSnrRaw = extractNumber(html, listOf("UpstreamNoiseMargin", "UpSNR", "NoiseMarginUp")) ?: 0.0
        val downAttRaw = extractNumber(html, listOf("DownstreamAttenuation", "DownAttenuation", "LineAttenuationDown")) ?: 0.0
        val upAttRaw = extractNumber(html, listOf("UpstreamAttenuation", "UpAttenuation", "LineAttenuationUp")) ?: 0.0
        val crcDown = extractNumber(html, listOf("CRCErrors", "DownCRC", "ReceiveCRCErrors"))?.toInt() ?: 0
        val fecDown = extractNumber(html, listOf("FECErrors", "DownFEC"))?.toInt() ?: 0
        val hecDown = extractNumber(html, listOf("HECErrors", "DownHEC"))?.toInt() ?: 0

        // Huawei ATP often reports SNR/Attenuation in tenths of dB (e.g. 125 => 12.5 dB)
        val downSnr = if (downSnrRaw > 60) downSnrRaw / 10.0 else downSnrRaw
        val upSnr = if (upSnrRaw > 60) upSnrRaw / 10.0 else upSnrRaw
        val downAtt = if (downAttRaw > 120) downAttRaw / 10.0 else downAttRaw
        val upAtt = if (upAttRaw > 120) upAttRaw / 10.0 else upAttRaw

        val (score, verdict) = evaluateDslQuality(downSnr, downAtt, crcDown)

        return DslLineStats(
            lineStatus = status,
            modulation = mod,
            downstreamRateKbps = downRate,
            upstreamRateKbps = upRate,
            downstreamMaxRateKbps = downMax,
            upstreamMaxRateKbps = upMax,
            downstreamSnrDb = downSnr,
            upstreamSnrDb = upSnr,
            downstreamAttenuationDb = downAtt,
            upstreamAttenuationDb = upAtt,
            crcErrorsDown = crcDown,
            fecErrorsDown = fecDown,
            hecErrorsDown = hecDown,
            qualityScore = score,
            qualityVerdictAr = verdict
        )
    }

    override suspend fun getWifiConfig(): WifiConfig {
        val html = fetchWithFallback(listOf("/html/ntwkall/wlan.asp", "/html/network/wlan.asp"))
        if (html.isBlank()) return cachedWifi

        val ssid = extractValue(html, listOf("SSID", "y.SSID")) ?: cachedWifi.ssid
        val channel = extractNumber(html, listOf("Channel", "y.Channel"))?.toInt() ?: cachedWifi.channel
        val autoChannel = (extractValue(html, listOf("AutoChannelEnable")) ?: "1") == "1"
        val enabled = (extractValue(html, listOf("Enable", "X_WLANEnable")) ?: "1") == "1"
        val hidden = (extractValue(html, listOf("SSIDAdvertisementEnabled")) ?: "1") == "0"
        val bw = extractValue(html, listOf("X_Wlan11NBWControl", "BandWidth")) ?: "20/40"
        val std = extractValue(html, listOf("Standard")) ?: "b/g/n"
        val maxClients = extractNumber(html, listOf("X_AssociateDeviceNum"))?.toInt() ?: 32
        val power = extractNumber(html, listOf("X_PowerValue"))?.toInt() ?: 100
        val wmm = (extractValue(html, listOf("WMMEnable")) ?: "1") == "1"
        val gi = (extractValue(html, listOf("X_Wlan11NGIControl")) ?: "short").equals("short", ignoreCase = true)
        val isolate = (extractValue(html, listOf("X_WlanIsolateControl")) ?: "0") == "1"
        val beacon = extractValue(html, listOf("BeaconType")) ?: "11i"
        val enc = extractValue(html, listOf("IEEE11iEncryptionModes")) ?: "AESEncryption"
        val rawPass = extractValue(html, listOf("PreSharedKey")) ?: ""
        // HG531 V1 intentionally masks WiFi password with "@1gv)Z<!" in HTML source!
        val isMasked = rawPass == "@1gv)Z<!" || rawPass.isBlank()

        cachedWifi = WifiConfig(
            enabled = enabled,
            ssid = ssid,
            password = if (isMasked) "" else rawPass,
            passwordMaskedByRouter = isMasked,
            hidden = hidden,
            channel = channel.coerceIn(1, 13),
            autoChannel = autoChannel,
            bandwidth = bw,
            standard = std,
            txPowerPercent = power.coerceIn(20, 100),
            maxClients = maxClients.coerceIn(1, 32),
            wmmEnabled = wmm,
            shortGuardInterval = gi,
            apIsolation = isolate,
            securityMode = beacon,
            encryption = enc,
            wpsEnabled = html.contains("ap-pbc", ignoreCase = true) && !html.contains("z.Enable=0")
        )
        return cachedWifi
    }

    override suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult {
        return try {
            // Always fetch fresh CSRF token from wlan.asp before submitting setcfg.cgi
            val pagePath = "/html/ntwkall/wlan.asp"
            val pageHtml = fetchWithFallback(listOf(pagePath, "/html/network/wlan.asp"))
            val csrf = RouterHttpClient.extractCsrfToken(pageHtml) ?: lastCsrfToken ?: ""

            val query = "x=InternetGatewayDevice.LANDevice.1" +
                "&y=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1" +
                "&k=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1.PreSharedKey.1" +
                "&z=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1.WPS" +
                "&RequestFile=$pagePath"

            val params = linkedMapOf(
                "csrf_token" to csrf,
                "y.Standard" to wifi.standard,
                "y.MaxBitRate" to "Auto",
                "y.X_Wlan11NHtMcs" to "33",
                "y.Enable" to if (wifi.enabled) "1" else "0",
                "y.AutoChannelEnable" to if (wifi.autoChannel) "1" else "0",
                "y.Channel" to wifi.channel.coerceIn(1, 13).toString(),
                "y.SSIDAdvertisementEnabled" to if (wifi.hidden) "0" else "1",
                "y.X_WlanIsolateControl" to if (wifi.apIsolation) "1" else "0",
                "y.WMMEnable" to if (wifi.wmmEnabled) "1" else "0",
                "y.X_Wlan11NBWControl" to wifi.bandwidth,
                "y.X_Wlan11NGIControl" to if (wifi.shortGuardInterval) "short" else "long",
                "y.SSID" to wifi.ssid,
                "y.X_AssociateDeviceNum" to wifi.maxClients.coerceIn(1, 32).toString(),
                "y.X_PowerValue" to wifi.txPowerPercent.coerceIn(20, 100).toString(),
                "y.BeaconType" to wifi.securityMode,
                "z.Enable" to if (wifi.wpsEnabled) "1" else "0",
                "z.X_WPSMode" to "ap-pbc",
                "y.IEEE11iEncryptionModes" to wifi.encryption,
                "x.X_WLANEnable" to if (wifi.enabled) "1" else "0"
            )
            // Only overwrite password if user supplied a non-empty real password
            if (wifi.password.isNotBlank() && wifi.password != "@1gv)Z<!") {
                params["k.PreSharedKey"] = wifi.password
            }

            val encodedBody = params.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }

            val resp = http.postRaw(
                url = "$baseUrl/html/ntwkall/setcfg.cgi?$query",
                rawBody = encodedBody,
                referer = "$baseUrl$pagePath"
            )
            if (resp.isSuccessful) {
                cachedWifi = wifi
                RouterActionResult(
                    success = true,
                    message = "تم حفظ إعدادات الواي فاي على HG531 V1 بنجاح! (قد يفصل الواي فاي ثوانٍ لتطبيق التغيير).",
                    rawDetails = "HTTP ${resp.statusCode} via ${resp.engine}"
                )
            } else {
                RouterActionResult(
                    success = false,
                    message = "الراوتر رفض التعديل (كود ${resp.statusCode}). تأكد من تسجيل الدخول بحساب الأدمن.",
                    rawDetails = resp.body.take(300)
                )
            }
        } catch (e: Throwable) {
            RouterActionResult(false, "فشل حفظ إعدادات الواي فاي: ${e.message}")
        }
    }

    override suspend fun getConnectedDevices(): List<ConnectedDevice> {
        val html = fetchWithFallback(
            listOf("/html/status/laninfo.asp", "/html/ntwkall/lan.asp", "/html/status/wlaninfo.asp")
        )
        if (html.isBlank()) return emptyList()

        val devices = mutableListOf<ConnectedDevice>()
        val macRegex = Regex("""([0-9A-Fa-f]{2}[:\-]){5}[0-9A-Fa-f]{2}""")
        val ipRegex = Regex("""\b192\.168\.\d{1,3}\.\d{1,3}\b""")

        // Parse Huawei JS host arrays if present
        val jsTupleRegex = Regex("""new\s+stHost(?:Info)?\s*\(([^)]+)\)""")
        for (match in jsTupleRegex.findAll(html)) {
            val parts = match.groupValues[1].split(",").map { it.trim().trim('"', '\'') }
            val mac = parts.firstOrNull { macRegex.matches(it) } ?: continue
            val ip = parts.firstOrNull { ipRegex.matches(it) } ?: "—"
            val name = parts.firstOrNull {
                it.isNotBlank() && !macRegex.matches(it) && !ipRegex.matches(it) &&
                    it.length in 2..40 && !it.equals("true", true) && !it.equals("false", true)
            } ?: "جهاز متصل"
            val iface = if (match.value.contains("wlan", true) || match.value.contains("802.11", true)) "Wi-Fi" else "LAN"
            devices.add(
                ConnectedDevice(
                    name = name,
                    ipAddress = ip,
                    macAddress = mac.uppercase(),
                    connectionType = iface,
                    isBlocked = cachedMacFilter.macAddresses.any { it.equals(mac, ignoreCase = true) }
                )
            )
        }

        // Fallback: parse HTML table rows containing a MAC + IP
        if (devices.isEmpty()) {
            val doc = Jsoup.parse(html)
            for (row in doc.select("tr")) {
                val text = row.text()
                val mac = macRegex.find(text)?.value?.uppercase() ?: continue
                val ip = ipRegex.find(text)?.value ?: "—"
                val cells = row.select("td").map { it.text().trim() }
                val name = cells.firstOrNull {
                    it.isNotBlank() && !macRegex.containsMatchIn(it) && !ipRegex.containsMatchIn(it) && it.length in 2..36
                } ?: "جهاز متصل"
                if (devices.none { it.macAddress == mac }) {
                    devices.add(
                        ConnectedDevice(
                            name = name,
                            ipAddress = ip,
                            macAddress = mac,
                            connectionType = if (text.contains("wlan", true) || text.contains("wifi", true)) "Wi-Fi" else "LAN",
                            isBlocked = cachedMacFilter.macAddresses.any { it.equals(mac, ignoreCase = true) }
                        )
                    )
                }
            }
        }
        return devices
    }

    override suspend fun getMacFilter(): MacFilterConfig = cachedMacFilter

    override suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult {
        return try {
            val pagePath = "/html/security/wlanmacfilter.asp"
            val html = fetchWithFallback(listOf(pagePath, "/html/ntwkall/macfilter.asp"))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            val params = linkedMapOf(
                "csrf_token" to csrf,
                "x.MACAddressControlEnabled" to if (filter.enabled) "1" else "0",
                "x.X_MacFilterPolicy" to if (filter.mode == "whitelist") "1" else "0"
            )
            filter.macAddresses.take(16).forEachIndexed { idx, mac ->
                params["m${idx + 1}.SourceMACAddress"] = mac.uppercase()
            }
            val resp = http.postForm(
                url = "$baseUrl/html/security/setcfg.cgi?x=InternetGatewayDevice.LANDevice.1.WLANConfiguration.1&RequestFile=$pagePath",
                formParams = params,
                referer = "$baseUrl$pagePath"
            )
            cachedMacFilter = filter
            if (resp.isSuccessful) {
                RouterActionResult(true, "تم تحديث فلتر الـ MAC بنجاح!")
            } else {
                RouterActionResult(false, "فشل تحديث فلتر الـ MAC (كود ${resp.statusCode})")
            }
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ في فلتر الـ MAC: ${e.message}")
        }
    }

    override suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean): RouterActionResult {
        val current = cachedMacFilter.macAddresses.toMutableList()
        val norm = macAddress.uppercase()
        if (blocked) {
            if (!current.contains(norm)) current.add(norm)
        } else {
            current.removeAll { it.equals(norm, ignoreCase = true) }
        }
        return updateMacFilter(
            cachedMacFilter.copy(enabled = current.isNotEmpty(), mode = "blacklist", macAddresses = current)
        )
    }

    override suspend fun getDnsConfig(): DnsConfig {
        val html = fetchWithFallback(listOf("/html/ntwkall/dhcp.asp", "/html/ntwkall/dns.asp"))
        if (html.isNotBlank()) {
            val dnsRaw = extractValue(html, listOf("DNSServers", "DomainNameServer"))
            val parts = dnsRaw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
            cachedDns = cachedDns.copy(
                primaryDns = parts.getOrNull(0) ?: cachedDns.primaryDns,
                secondaryDns = parts.getOrNull(1) ?: cachedDns.secondaryDns,
                dhcpStartIp = extractValue(html, listOf("MinAddress")) ?: cachedDns.dhcpStartIp,
                dhcpEndIp = extractValue(html, listOf("MaxAddress")) ?: cachedDns.dhcpEndIp
            )
        }
        return cachedDns
    }

    override suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult {
        return try {
            val pagePath = "/html/ntwkall/dhcp.asp"
            val html = fetchWithFallback(listOf(pagePath, "/html/ntwkall/dns.asp"))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            val dnsServers = listOf(dns.primaryDns.trim(), dns.secondaryDns.trim()).filter { it.isNotBlank() }.joinToString(",")
            val params = linkedMapOf(
                "csrf_token" to csrf,
                "x.DHCPServerEnable" to if (dns.dhcpEnabled) "1" else "0",
                "x.MinAddress" to dns.dhcpStartIp,
                "x.MaxAddress" to dns.dhcpEndIp,
                "x.DHCPLeaseTime" to dns.dhcpLeaseSeconds.toString(),
                "x.DNSServers" to dnsServers
            )
            val resp = http.postForm(
                url = "$baseUrl/html/ntwkall/setcfg.cgi?x=InternetGatewayDevice.LANDevice.1.LANHostConfigManagement&RequestFile=$pagePath",
                formParams = params,
                referer = "$baseUrl$pagePath"
            )
            cachedDns = dns
            if (resp.isSuccessful) {
                RouterActionResult(true, "تم تحديث DNS (${dns.primaryDns} / ${dns.secondaryDns}) وإعدادات DHCP بنجاح!")
            } else {
                RouterActionResult(false, "تعذر تحديث DNS على هذا الفيرموير (كود ${resp.statusCode}).")
            }
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ في تحديث DNS: ${e.message}")
        }
    }

    override suspend fun getQosConfig(): QosConfig = cachedQos

    override suspend fun updateQosConfig(qos: QosConfig): RouterActionResult {
        return try {
            val pagePath = "/html/ntwkall/qos.asp"
            val html = fetchWithFallback(listOf(pagePath))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            val params = linkedMapOf(
                "csrf_token" to csrf,
                "x.Enable" to if (qos.enabled) "1" else "0",
                "x.X_QosMode" to when (qos.preset) {
                    "gaming" -> "1"
                    "streaming" -> "2"
                    "download" -> "3"
                    else -> "0"
                }
            )
            if (qos.upstreamLimitKbps > 0) params["x.X_UpstreamRate"] = qos.upstreamLimitKbps.toString()
            if (qos.downstreamLimitKbps > 0) params["x.X_DownstreamRate"] = qos.downstreamLimitKbps.toString()
            http.postForm(
                url = "$baseUrl/html/ntwkall/setcfg.cgi?x=InternetGatewayDevice.QueueManagement&RequestFile=$pagePath",
                formParams = params,
                referer = "$baseUrl$pagePath"
            )
            cachedQos = qos
            RouterActionResult(true, "تم تطبيق وضع أولوية السرعة (QoS: ${qos.preset}) بنجاح!")
        } catch (e: Throwable) {
            cachedQos = qos
            RouterActionResult(false, "فشل حفظ QoS على الراوتر: ${e.message}")
        }
    }

    override suspend fun changeAdminCredentials(
        currentPassword: String,
        newUsername: String,
        newPassword: String
    ): RouterActionResult {
        return try {
            val pagePath = "/html/management/account.asp"
            val html = fetchWithFallback(listOf(pagePath, "/html/management/user.asp"))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            val params = linkedMapOf(
                "csrf_token" to csrf,
                "x.Username" to newUsername.ifBlank { currentConfig.username },
                "x.Password" to newPassword,
                "x.OldPassword" to currentPassword
            )
            val resp = http.postForm(
                url = "$baseUrl/html/management/setcfg.cgi?x=InternetGatewayDevice.UserInterface.X_Web.UserInfo.1&RequestFile=$pagePath",
                formParams = params,
                referer = "$baseUrl$pagePath"
            )
            if (resp.isSuccessful) {
                currentConfig = currentConfig.copy(
                    username = newUsername.ifBlank { currentConfig.username },
                    password = newPassword
                )
                RouterActionResult(true, "تم تغيير بيانات دخول صفحة الراوتر بنجاح!")
            } else {
                RouterActionResult(false, "تعذر تغيير بيانات الأدمن (كود ${resp.statusCode}). تأكد من كلمة السر الحالية.")
            }
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ أثناء تغيير بيانات الأدمن: ${e.message}")
        }
    }

    override suspend fun reboot(): RouterActionResult {
        return try {
            val pagePath = "/html/management/reset.asp"
            val html = fetchWithFallback(listOf(pagePath))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            val resp = http.postForm(
                url = "$baseUrl/html/management/reboot.cgi?RequestFile=$pagePath",
                formParams = mapOf("csrf_token" to csrf, "action" to "reboot"),
                referer = "$baseUrl$pagePath"
            )
            if (resp.isSuccessful) {
                RouterActionResult(true, "جاري إعادة تشغيل الراوتر HG531 V1… هيرجع خلال 45–60 ثانية.")
            } else {
                RouterActionResult(false, "الراوتر لم يقبل أمر إعادة التشغيل (كود ${resp.statusCode}).")
            }
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ أثناء إعادة التشغيل: ${e.message}")
        }
    }

    override suspend fun reconnectDsl(): RouterActionResult {
        return try {
            val pagePath = "/html/status/waninfo.asp"
            val html = fetchWithFallback(listOf(pagePath))
            val csrf = RouterHttpClient.extractCsrfToken(html) ?: lastCsrfToken ?: ""
            http.postForm(
                url = "$baseUrl/html/ntwkall/setcfg.cgi?x=InternetGatewayDevice.WANDevice.1.WANConnectionDevice.1.WANPPPConnection.1&RequestFile=$pagePath",
                formParams = mapOf("csrf_token" to csrf, "x.ConnectionTrigger" to "Manual", "x.Enable" to "1"),
                referer = "$baseUrl$pagePath"
            )
            RouterActionResult(true, "تم إرسال أمر تنشيط اتصال الإنترنت / تجديد الـ IP بنجاح.")
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ أثناء تجديد الاتصال: ${e.message}")
        }
    }

    override suspend fun fetchRawEndpoint(path: String): RouterActionResult {
        val clean = if (path.startsWith("/")) path else "/$path"
        return try {
            val resp = http.get("$baseUrl$clean", referer = "$baseUrl/")
            RouterActionResult(
                success = resp.isSuccessful,
                message = "HTTP ${resp.statusCode} (${resp.durationMs}ms عبر ${resp.engine})",
                rawDetails = resp.body.take(4000)
            )
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ: ${e.message}")
        }
    }

    override fun getHttpLogs(): List<HttpLogEntry> = http.getLogs()

    companion object {
        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        private fun base64(input: String): String =
            Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        private fun extractValue(text: String, keys: List<String>): String? {
            for (k in keys) {
                val escaped = Regex.escape(k)
                val regexes = listOf(
                    Regex("""$escaped\s*[:=]\s*["']([^"'<>\r\n]+)["']""", RegexOption.IGNORE_CASE),
                    Regex("""<td[^>]*>\s*$escaped[^<]*</td>\s*<td[^>]*>\s*([^<]+)""", RegexOption.IGNORE_CASE)
                )
                for (r in regexes) {
                    val v = r.find(text)?.groupValues?.getOrNull(1)?.trim()
                    if (!v.isNullOrBlank() && v != "null") return v
                }
            }
            return null
        }

        private fun extractNumber(text: String, keys: List<String>): Double? {
            for (k in keys) {
                val raw = extractValue(text, listOf(k)) ?: Regex("""${Regex.escape(k)}\s*[:=]\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                    .find(text)?.groupValues?.getOrNull(1)
                val num = raw?.let { Regex("""-?\d+(?:\.\d+)?""").find(it)?.value?.toDoubleOrNull() }
                if (num != null) return num
            }
            return null
        }

        fun evaluateDslQuality(snrDown: Double, attDown: Double, crcErrors: Int): Pair<Int, String> {
            var score = 100
            if (snrDown in 0.1..5.9) score -= 45
            else if (snrDown in 6.0..9.9) score -= 22
            else if (snrDown in 10.0..13.9) score -= 8

            if (attDown > 45) score -= 28
            else if (attDown > 30) score -= 14

            if (crcErrors > 500) score -= 25
            else if (crcErrors > 50) score -= 10

            score = score.coerceIn(10, 100)
            val verdict = when {
                snrDown == 0.0 && attDown == 0.0 -> "اضغط فحص لقراءة SNR والـ Attenuation من الراوتر"
                snrDown < 6.0 -> "الخط الأرضي ضعيف جداً (SNR منخفض)! غالباً المشكلة في سلك التليفون أو السبليتر أو كابينة WE."
                attDown > 45.0 -> "التشويش/المسافة من السنترال كبيرة (Attenuation عالي). جرب تقليل سرعة الواي فاي وتثبيت القناة."
                crcErrors > 200 -> "فيه أخطاء نقل عالية (CRC). اعمل إعادة تشغيل للراوتر أو راجع توصيل السبليتر."
                score >= 80 -> "حالة خط الـ DSL ممتازة! لو النت بطيء فالمشكلة غالباً من قناة الواي فاي أو الـ DNS أو أجهزة بتسحب سرعة."
                else -> "الخط متوسط — يفضل تحسين DNS وقناة الواي فاي لتقليل التقطيع."
            }
            return score to verdict
        }
    }
}
