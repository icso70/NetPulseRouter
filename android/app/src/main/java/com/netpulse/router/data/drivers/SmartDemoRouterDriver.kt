package com.netpulse.router.data.drivers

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
import kotlinx.coroutines.delay

/**
 * Clearly-labeled Simulation / Demo driver so the user can test every screen,
 * speed optimization, MCP tool, and Gemini AI diagnostic before connecting to 192.168.1.1.
 * All status objects explicitly carry `isDemo = true`.
 */
class SmartDemoRouterDriver : RouterDriver {
    override val profileType = RouterProfileType.DEMO
    override val displayName = "وضع التجربة (HG531 V1 محاكاة)"
    override val capabilities = RouterCapabilities(guestWifi = true)

    private var wifi = WifiConfig(
        enabled = true,
        ssid = "WE_Home_HG531",
        password = "••••••••",
        passwordMaskedByRouter = true,
        hidden = false,
        channel = 6,
        autoChannel = true,
        bandwidth = "20/40",
        standard = "b/g/n",
        txPowerPercent = 80,
        maxClients = 16,
        wmmEnabled = true,
        shortGuardInterval = false,
        apIsolation = false,
        securityMode = "11i",
        encryption = "TKIPandAESEncryption",
        wpsEnabled = true,
        guestEnabled = false,
        guestSsid = "WE_Guest"
    )

    private var dns = DnsConfig(
        primaryDns = "163.121.128.134",
        secondaryDns = "163.121.128.135",
        dhcpEnabled = true,
        dhcpStartIp = "192.168.1.2",
        dhcpEndIp = "192.168.1.100",
        dhcpLeaseSeconds = 86400
    )

    private var qos = QosConfig(enabled = false, preset = "balanced")
    private var macFilter = MacFilterConfig(enabled = false, mode = "blacklist", macAddresses = emptyList())
    private var adminUser = "admin"
    private var uptimeSec = 412850L

    private val devices = mutableListOf(
        ConnectedDevice("هاتف أحمد (Samsung)", "192.168.1.12", "A4:50:46:9C:11:2A", "Wi-Fi", -48, "21h 14m"),
        ConnectedDevice("لابتوب العمل (Dell)", "192.168.1.18", "DC:41:A9:3B:77:0F", "Wi-Fi", -56, "18h 40m"),
        ConnectedDevice("تلفزيون الصالة (LG Smart)", "192.168.1.22", "78:5D:C8:44:02:91", "LAN", null, "23h 55m"),
        ConnectedDevice("تابلت الأولاد", "192.168.1.27", "F0:24:75:18:C2:6E", "Wi-Fi", -72, "06h 12m"),
        ConnectedDevice("جهاز غير معروف", "192.168.1.33", "3C:5A:B4:D1:88:19", "Wi-Fi", -79, "01h 05m")
    )

    private val logs = mutableListOf(
        HttpLogEntry(method = "PROBE", url = "https://192.168.1.1/", statusCode = 200, durationMs = 42, engine = "BCJSSE-Legacy", note = "TLSv1.0 TLS_RSA_WITH_AES_128_CBC_SHA (محاكاة)"),
        HttpLogEntry(method = "POST", url = "https://192.168.1.1/index/login.cgi", statusCode = 200, durationMs = 88, engine = "BCJSSE-Legacy", note = "Demo login OK")
    )

    override suspend fun probe(config: RouterConnectionConfig) = TlsProbeInfo(
        reachable = true,
        protocol = "HTTPS",
        tlsVersion = "TLSv1 (محاكاة)",
        cipherSuite = "TLS_RSA_WITH_AES_128_CBC_SHA",
        usedBouncyCastleFallback = true,
        certificateSubject = "CN=192.168.1.1, O=Huawei",
        httpStatus = 200,
        serverHeader = "ATP-HTTPD",
        latencyMs = 14,
        notes = "وضع التجربة نشط — اضبط وضع الاتصال على Huawei HG531 V1 للتحكم الحقيقي في راوترك."
    )

    override suspend fun login(config: RouterConnectionConfig): RouterActionResult {
        delay(350)
        return RouterActionResult(
            success = true,
            message = "تم الدخول في وضع التجربة (Simulation) — كل التغييرات محاكاة آمنة لحين ربط الراوتر الحقيقي."
        )
    }

    override suspend fun logout() = RouterActionResult(true, "تم الخروج من وضع التجربة.")

    override suspend fun getSystemStatus(): RouterSystemStatus = RouterSystemStatus(
        connected = true,
        isDemo = true,
        modelName = "HG531 V1 (وضع التجربة)",
        manufacturer = "Huawei / WE",
        firmwareVersion = "V100R001C01B019",
        hardwareVersion = "VER.A",
        serialNumber = "DEMO-HG531V1-2026",
        uptimeSeconds = uptimeSec,
        cpuLoadPercent = 38,
        memoryUsedPercent = 64,
        wanStatus = "Connected",
        wanIp = "197.52.14.82",
        pppoeUsername = "demo@tedata.net.eg",
        gatewayIp = "192.168.1.1",
        detectedProfile = profileType,
        tlsInfo = TlsProbeInfo(
            reachable = true,
            protocol = "HTTPS",
            tlsVersion = "TLSv1",
            cipherSuite = "TLS_RSA_WITH_AES_128_CBC_SHA",
            usedBouncyCastleFallback = true,
            httpStatus = 200,
            latencyMs = 14
        )
    )

    override suspend fun getDslStats(): DslLineStats {
        val (score, verdict) = HuaweiHg531V1Driver.evaluateDslQuality(11.4, 24.5, 34)
        return DslLineStats(
            lineStatus = "Showtime (Up)",
            modulation = "ADSL2+ (Annex M)",
            downstreamRateKbps = 14320,
            upstreamRateKbps = 1024,
            downstreamMaxRateKbps = 18640,
            upstreamMaxRateKbps = 1280,
            downstreamSnrDb = 11.4,
            upstreamSnrDb = 13.8,
            downstreamAttenuationDb = 24.5,
            upstreamAttenuationDb = 15.2,
            downstreamPowerDbm = 18.9,
            upstreamPowerDbm = 12.1,
            crcErrorsDown = 34,
            crcErrorsUp = 5,
            fecErrorsDown = 1840,
            hecErrorsDown = 12,
            qualityScore = score,
            qualityVerdictAr = verdict
        )
    }

    override suspend fun getWifiConfig(): WifiConfig = wifi

    override suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult {
        delay(300)
        this.wifi = wifi.copy(passwordMaskedByRouter = false)
        logs.add(HttpLogEntry(method = "POST", url = "https://192.168.1.1/html/ntwkall/setcfg.cgi", statusCode = 200, durationMs = 120, engine = "Demo-Sim", note = "WiFi updated: ${wifi.ssid} ch=${wifi.channel}"))
        return RouterActionResult(true, "تم حفظ إعدادات الواي فاي بنجاح (وضع التجربة)!")
    }

    override suspend fun getConnectedDevices(): List<ConnectedDevice> =
        devices.map { d -> d.copy(isBlocked = macFilter.macAddresses.any { it.equals(d.macAddress, true) }) }

    override suspend fun getMacFilter(): MacFilterConfig = macFilter

    override suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult {
        macFilter = filter
        return RouterActionResult(true, "تم تحديث قائمة الحظر (${filter.macAddresses.size} جهاز).")
    }

    override suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean): RouterActionResult {
        val list = macFilter.macAddresses.toMutableList()
        if (blocked && list.none { it.equals(macAddress, true) }) list.add(macAddress.uppercase())
        if (!blocked) list.removeAll { it.equals(macAddress, true) }
        macFilter = macFilter.copy(enabled = list.isNotEmpty(), macAddresses = list)
        return RouterActionResult(true, if (blocked) "تم حظر الجهاز $macAddress (وضع التجربة)." else "تم فك حظر الجهاز $macAddress.")
    }

    override suspend fun getDnsConfig(): DnsConfig = dns

    override suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult {
        this.dns = dns
        return RouterActionResult(true, "تم تغيير DNS إلى ${dns.primaryDns} / ${dns.secondaryDns} (وضع التجربة)!")
    }

    override suspend fun getQosConfig(): QosConfig = qos

    override suspend fun updateQosConfig(qos: QosConfig): RouterActionResult {
        this.qos = qos
        return RouterActionResult(true, "تم تفعيل أولوية السرعة (${qos.preset}) بنجاح!")
    }

    override suspend fun changeAdminCredentials(
        currentPassword: String,
        newUsername: String,
        newPassword: String
    ): RouterActionResult {
        adminUser = newUsername.ifBlank { adminUser }
        return RouterActionResult(true, "تم تغيير اسم المستخدم إلى $adminUser وكلمة سر الأدمن (وضع التجربة).")
    }

    override suspend fun reboot(): RouterActionResult {
        uptimeSec = 12
        return RouterActionResult(true, "تم إرسال أمر إعادة تشغيل الراوتر (وضع التجربة — تصفير Uptime).")
    }

    override suspend fun reconnectDsl(): RouterActionResult =
        RouterActionResult(true, "تم تنشيط خط الـ DSL وتجديد الاتصال (وضع التجربة).")

    override suspend fun fetchRawEndpoint(path: String): RouterActionResult =
        RouterActionResult(
            true,
            "HTTP 200 (محاكاة) - $path",
            "{\n  \"model\": \"HG531 V1\",\n  \"mode\": \"demo\",\n  \"path\": \"$path\",\n  \"note\": \"Switch to Real Huawei HG531 V1 profile in System tab to query your live router.\"\n}"
        )

    override fun getHttpLogs(): List<HttpLogEntry> = logs.toList().takeLast(40).reversed()
}
