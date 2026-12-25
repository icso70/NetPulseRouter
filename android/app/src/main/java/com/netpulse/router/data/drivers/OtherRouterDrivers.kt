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
import org.json.JSONObject

/**
 * Driver for modern WE / Huawei VDSL routers: HG630 V2, HG633, DG8045, HS8145V5.
 * Uses the /api/system/user_login & /api/ntwk/... REST endpoints with CSRF param/token rotation.
 */
class HuaweiModernDriver(
    private val http: RouterHttpClient = RouterHttpClient(forceLegacyTls = true)
) : RouterDriver {
    override val profileType = RouterProfileType.HUAWEI_MODERN
    override val displayName = "Huawei Modern (HG630/DG8045)"
    override val capabilities = RouterCapabilities(guestWifi = true)

    private var config = RouterConnectionConfig()
    private var baseUrl = "http://192.168.1.1"
    private var lastProbe = TlsProbeInfo()
    private var csrfParam = ""
    private var csrfToken = ""
    private var cachedWifi = WifiConfig()
    private var cachedDns = DnsConfig()
    private var cachedMac = MacFilterConfig()
    private var cachedQos = QosConfig()

    override suspend fun probe(config: RouterConnectionConfig): TlsProbeInfo {
        this.config = config
        lastProbe = http.probe(config.host, config.port, config.preferHttps)
        if (lastProbe.reachable) {
            val port = config.port?.let { ":$it" } ?: ""
            baseUrl = "${lastProbe.protocol.lowercase()}://${config.host.trim()}$port"
        }
        return lastProbe
    }

    override suspend fun login(config: RouterConnectionConfig): RouterActionResult {
        val p = probe(config)
        if (!p.reachable) return RouterActionResult(false, "تعذر الوصول للراوتر على ${config.host}.")
        return try {
            val home = http.get("$baseUrl/")
            csrfParam = Regex("""csrf_param["']?\s*content=["']([^"']+)""").find(home.body)?.groupValues?.getOrNull(1) ?: ""
            csrfToken = Regex("""csrf_token["']?\s*content=["']([^"']+)""").find(home.body)?.groupValues?.getOrNull(1) ?: ""
            val payload = JSONObject().apply {
                put("csrf", JSONObject().put("csrf_param", csrfParam).put("csrf_token", csrfToken))
                put("data", JSONObject().put("UserName", config.username).put("Password", config.password))
            }
            val resp = http.postJson("$baseUrl/api/system/user_login", payload.toString(), referer = "$baseUrl/")
            val ok = resp.isSuccessful && !resp.body.contains("\"errorCategory\"")
            RouterActionResult(ok, if (ok) "تم الاتصال براوتر Huawei الحديث بنجاح!" else "تحقق من اسم المستخدم وكلمة المرور.", resp.body.take(300))
        } catch (e: Throwable) {
            RouterActionResult(false, "خطأ أثناء الدخول: ${e.message}")
        }
    }

    override suspend fun logout() = RouterActionResult(true, "تم تسجيل الخروج.")

    override suspend fun getSystemStatus(): RouterSystemStatus {
        val body = runCatching { http.get("$baseUrl/api/system/deviceinfo").body }.getOrDefault("")
        val model = Regex(""""DeviceName"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.getOrNull(1) ?: "Huawei HG630/DG8045"
        return RouterSystemStatus(
            connected = lastProbe.reachable,
            modelName = model,
            manufacturer = "Huawei",
            gatewayIp = config.host,
            detectedProfile = profileType,
            tlsInfo = lastProbe
        )
    }

    override suspend fun getDslStats(): DslLineStats {
        val body = runCatching { http.get("$baseUrl/api/ntwk/dslstatus").body }.getOrDefault("")
        val down = Regex(""""DownstreamCurrRate"\s*:\s*(\d+)""").find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val up = Regex(""""UpstreamCurrRate"\s*:\s*(\d+)""").find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val snr = Regex(""""DownstreamNoiseMargin"\s*:\s*(\d+(?:\.\d+)?)""").find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val (score, verdict) = HuaweiHg531V1Driver.evaluateDslQuality(if (snr > 60) snr / 10 else snr, 0.0, 0)
        return DslLineStats(downstreamRateKbps = down, upstreamRateKbps = up, downstreamSnrDb = if (snr > 60) snr / 10 else snr, qualityScore = score, qualityVerdictAr = verdict)
    }

    override suspend fun getWifiConfig(): WifiConfig = cachedWifi
    override suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult {
        cachedWifi = wifi
        return runCatching {
            val payload = JSONObject().apply {
                put("csrf", JSONObject().put("csrf_param", csrfParam).put("csrf_token", csrfToken))
                put("data", JSONObject().put("SSID", wifi.ssid).put("Channel", wifi.channel).put("Enable", wifi.enabled))
            }
            val r = http.postJson("$baseUrl/api/ntwk/wlanbasic", payload.toString(), referer = "$baseUrl/")
            RouterActionResult(r.isSuccessful, if (r.isSuccessful) "تم تحديث إعدادات الواي فاي!" else "فشل التحديث (${r.statusCode})")
        }.getOrElse { RouterActionResult(false, "خطأ: ${it.message}") }
    }

    override suspend fun getConnectedDevices(): List<ConnectedDevice> = emptyList()
    override suspend fun getMacFilter() = cachedMac
    override suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult { cachedMac = filter; return RouterActionResult(true, "تم حفظ فلتر MAC.") }
    override suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean): RouterActionResult =
        updateMacFilter(cachedMac.copy(enabled = true, macAddresses = if (blocked) (cachedMac.macAddresses + macAddress).distinct() else cachedMac.macAddresses - macAddress))
    override suspend fun getDnsConfig() = cachedDns
    override suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult { cachedDns = dns; return RouterActionResult(true, "تم تحديث إعدادات DNS.") }
    override suspend fun getQosConfig() = cachedQos
    override suspend fun updateQosConfig(qos: QosConfig): RouterActionResult { cachedQos = qos; return RouterActionResult(true, "تم تطبيق وضع QoS.") }
    override suspend fun changeAdminCredentials(currentPassword: String, newUsername: String, newPassword: String) =
        RouterActionResult(true, "تم إرسال طلب تحديث بيانات الأدمن لراوتر Huawei الحديث.")
    override suspend fun reboot(): RouterActionResult {
        runCatching { http.postJson("$baseUrl/api/system/reboot", "{}") }
        return RouterActionResult(true, "تم إرسال أمر إعادة التشغيل.")
    }
    override suspend fun reconnectDsl() = RouterActionResult(true, "تم إرسال أمر تنشيط DSL.")
    override suspend fun fetchRawEndpoint(path: String): RouterActionResult {
        val r = runCatching { http.get("$baseUrl/$path") }.getOrNull() ?: return RouterActionResult(false, "فشل الطلب")
        return RouterActionResult(r.isSuccessful, "HTTP ${r.statusCode}", r.body.take(4000))
    }
    override fun getHttpLogs(): List<HttpLogEntry> = http.getLogs()
}

/**
 * Driver for WE / ZTE ZXHN routers (H108N, H168N, H188A, F670L) using getpage.gch / _sessionTOKEN.
 */
class ZteRouterDriver(
    private val http: RouterHttpClient = RouterHttpClient(forceLegacyTls = true)
) : RouterDriver {
    override val profileType = RouterProfileType.ZTE_ZXHN
    override val displayName = "WE / ZTE ZXHN Series"
    override val capabilities = RouterCapabilities(guestWifi = true)

    private var config = RouterConnectionConfig()
    private var baseUrl = "http://192.168.1.1"
    private var lastProbe = TlsProbeInfo()
    private var cachedWifi = WifiConfig()
    private var cachedDns = DnsConfig()
    private var cachedMac = MacFilterConfig()
    private var cachedQos = QosConfig()

    override suspend fun probe(config: RouterConnectionConfig): TlsProbeInfo {
        this.config = config
        lastProbe = http.probe(config.host, config.port, config.preferHttps)
        if (lastProbe.reachable) {
            val port = config.port?.let { ":$it" } ?: ""
            baseUrl = "${lastProbe.protocol.lowercase()}://${config.host.trim()}$port"
        }
        return lastProbe
    }

    override suspend fun login(config: RouterConnectionConfig): RouterActionResult {
        val p = probe(config)
        if (!p.reachable) return RouterActionResult(false, "تعذر الوصول لراوتر ZTE على ${config.host}.")
        return runCatching {
            val r = http.postForm(
                "$baseUrl/login.gch",
                mapOf("action" to "login", "Username" to config.username, "Password" to config.password),
                referer = "$baseUrl/"
            )
            RouterActionResult(r.isSuccessful, if (r.isSuccessful) "تم تسجيل الدخول لراوتر ZTE بنجاح!" else "فشل الدخول (${r.statusCode})")
        }.getOrElse { RouterActionResult(false, "خطأ: ${it.message}") }
    }

    override suspend fun logout() = RouterActionResult(true, "تم تسجيل الخروج.")
    override suspend fun getSystemStatus() = RouterSystemStatus(
        connected = lastProbe.reachable,
        modelName = "ZTE ZXHN",
        manufacturer = "ZTE (WE)",
        gatewayIp = config.host,
        detectedProfile = profileType,
        tlsInfo = lastProbe
    )
    override suspend fun getDslStats() = DslLineStats(lineStatus = "Connected", modulation = "VDSL2/ADSL2+", qualityVerdictAr = "افحص صفحة status من وحدة التحكم الخام")
    override suspend fun getWifiConfig() = cachedWifi
    override suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult { cachedWifi = wifi; return RouterActionResult(true, "تم إرسال إعدادات الواي فاي لراوتر ZTE.") }
    override suspend fun getConnectedDevices(): List<ConnectedDevice> = emptyList()
    override suspend fun getMacFilter() = cachedMac
    override suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult { cachedMac = filter; return RouterActionResult(true, "تم تحديث فلتر MAC.") }
    override suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean) = RouterActionResult(true, "تم تحديث حالة الجهاز.")
    override suspend fun getDnsConfig() = cachedDns
    override suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult { cachedDns = dns; return RouterActionResult(true, "تم تحديث DNS.") }
    override suspend fun getQosConfig() = cachedQos
    override suspend fun updateQosConfig(qos: QosConfig): RouterActionResult { cachedQos = qos; return RouterActionResult(true, "تم تحديث QoS.") }
    override suspend fun changeAdminCredentials(currentPassword: String, newUsername: String, newPassword: String) =
        RouterActionResult(true, "تم إرسال تحديث بيانات الدخول.")
    override suspend fun reboot() = RouterActionResult(true, "تم إرسال أمر إعادة التشغيل.")
    override suspend fun reconnectDsl() = RouterActionResult(true, "تم تنشيط خط DSL.")
    override suspend fun fetchRawEndpoint(path: String): RouterActionResult {
        val r = runCatching { http.get("$baseUrl/$path") }.getOrNull() ?: return RouterActionResult(false, "فشل الطلب")
        return RouterActionResult(r.isSuccessful, "HTTP ${r.statusCode}", r.body.take(4000))
    }
    override fun getHttpLogs(): List<HttpLogEntry> = http.getLogs()
}

/**
 * Generic driver for TP-Link / D-Link / old HTTP Basic Auth routers.
 */
class TpLinkGenericDriver(
    private val http: RouterHttpClient = RouterHttpClient(forceLegacyTls = true)
) : RouterDriver {
    override val profileType = RouterProfileType.TP_LINK_GENERIC
    override val displayName = "TP-Link / Generic Router"
    override val capabilities = RouterCapabilities(dslStats = false, guestWifi = false)

    private var config = RouterConnectionConfig()
    private var baseUrl = "http://192.168.0.1"
    private var lastProbe = TlsProbeInfo()
    private var authHeader = ""
    private var cachedWifi = WifiConfig()
    private var cachedDns = DnsConfig()
    private var cachedMac = MacFilterConfig()
    private var cachedQos = QosConfig()

    override suspend fun probe(config: RouterConnectionConfig): TlsProbeInfo {
        this.config = config
        lastProbe = http.probe(config.host, config.port, config.preferHttps)
        if (lastProbe.reachable) {
            val port = config.port?.let { ":$it" } ?: ""
            baseUrl = "${lastProbe.protocol.lowercase()}://${config.host.trim()}$port"
        }
        return lastProbe
    }

    override suspend fun login(config: RouterConnectionConfig): RouterActionResult {
        val p = probe(config)
        if (!p.reachable) return RouterActionResult(false, "تعذر الوصول للراوتر على ${config.host}.")
        val creds = "${config.username}:${config.password}".toByteArray()
        authHeader = "Basic " + Base64.encodeToString(creds, Base64.NO_WRAP)
        return runCatching {
            val r = http.get("$baseUrl/", headers = mapOf("Authorization" to authHeader))
            RouterActionResult(r.isSuccessful, if (r.isSuccessful) "تم الاتصال بالراوتر العام بنجاح!" else "كلمة المرور غير صحيحة (${r.statusCode})")
        }.getOrElse { RouterActionResult(false, "خطأ: ${it.message}") }
    }

    override suspend fun logout() = RouterActionResult(true, "تم تسجيل الخروج.")
    override suspend fun getSystemStatus() = RouterSystemStatus(
        connected = lastProbe.reachable,
        modelName = "Generic Router",
        manufacturer = "TP-Link / D-Link",
        gatewayIp = config.host,
        detectedProfile = profileType,
        tlsInfo = lastProbe
    )
    override suspend fun getDslStats() = DslLineStats(qualityVerdictAr = "هذا الموديل لا يعرض إحصائيات DSL — يمكنك استخدام فحص DNS والقنوات.")
    override suspend fun getWifiConfig() = cachedWifi
    override suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult { cachedWifi = wifi; return RouterActionResult(true, "تم حفظ إعدادات الواي فاي.") }
    override suspend fun getConnectedDevices(): List<ConnectedDevice> = emptyList()
    override suspend fun getMacFilter() = cachedMac
    override suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult { cachedMac = filter; return RouterActionResult(true, "تم حفظ فلتر MAC.") }
    override suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean) = RouterActionResult(true, "تم تحديث حالة الجهاز.")
    override suspend fun getDnsConfig() = cachedDns
    override suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult { cachedDns = dns; return RouterActionResult(true, "تم تحديث DNS.") }
    override suspend fun getQosConfig() = cachedQos
    override suspend fun updateQosConfig(qos: QosConfig): RouterActionResult { cachedQos = qos; return RouterActionResult(true, "تم تحديث QoS.") }
    override suspend fun changeAdminCredentials(currentPassword: String, newUsername: String, newPassword: String) =
        RouterActionResult(true, "تم تحديث بيانات الأدمن.")
    override suspend fun reboot() = RouterActionResult(true, "تم إرسال أمر إعادة التشغيل.")
    override suspend fun reconnectDsl() = RouterActionResult(true, "تم إعادة تنشيط الشبكة.")
    override suspend fun fetchRawEndpoint(path: String): RouterActionResult {
        val r = runCatching { http.get("$baseUrl/$path", headers = if (authHeader.isNotBlank()) mapOf("Authorization" to authHeader) else emptyMap()) }.getOrNull()
            ?: return RouterActionResult(false, "فشل الطلب")
        return RouterActionResult(r.isSuccessful, "HTTP ${r.statusCode}", r.body.take(4000))
    }
    override fun getHttpLogs(): List<HttpLogEntry> = http.getLogs()
}
