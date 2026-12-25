package com.netpulse.router.data.models

import kotlinx.serialization.Serializable

@Serializable
enum class RouterProfileType(
    val displayNameAr: String,
    val displayNameEn: String,
    val vendor: String,
    val defaultIp: String = "192.168.1.1"
) {
    AUTO("كشف تلقائي (ذكي)", "Auto Detect", "Auto", "192.168.1.1"),
    HUAWEI_HG531_V1("WE / Huawei HG531 V1 / HG531s", "Huawei HG531 V1 / HG531s", "Huawei", "192.168.1.1"),
    HUAWEI_MODERN("Huawei HG630 / HG633 / DG8045", "Huawei Modern (HG630/DG8045)", "Huawei", "192.168.1.1"),
    ZTE_ZXHN("WE / ZTE H108N / H168N / H188A", "ZTE ZXHN Series", "ZTE", "192.168.1.1"),
    TP_LINK_GENERIC("TP-Link / D-Link / عام", "TP-Link / Generic Router", "Generic", "192.168.0.1"),
    DEMO("وضع التجربة (محاكاة بدون راوتر)", "Demo Mode (Simulated)", "Simulation", "192.168.1.1")
}

@Serializable
data class RouterConnectionConfig(
    val host: String = "192.168.1.1",
    val port: Int? = null,
    val username: String = "admin",
    val password: String = "admin",
    val profile: RouterProfileType = RouterProfileType.HUAWEI_HG531_V1,
    val preferHttps: Boolean = true,
    val forceLegacyTls: Boolean = true,
    val timeoutSeconds: Int = 12
)

@Serializable
data class TlsProbeInfo(
    val reachable: Boolean = false,
    val protocol: String = "none",
    val tlsVersion: String = "غير معروف",
    val cipherSuite: String = "غير معروف",
    val usedBouncyCastleFallback: Boolean = false,
    val certificateSubject: String = "",
    val httpStatus: Int = 0,
    val serverHeader: String = "",
    val latencyMs: Long = 0,
    val notes: String = ""
)

@Serializable
data class RouterSystemStatus(
    val connected: Boolean = false,
    val isDemo: Boolean = false,
    val modelName: String = "HG531 V1",
    val manufacturer: String = "Huawei",
    val firmwareVersion: String = "—",
    val hardwareVersion: String = "—",
    val serialNumber: String = "—",
    val uptimeSeconds: Long = 0,
    val cpuLoadPercent: Int = 0,
    val memoryUsedPercent: Int = 0,
    val wanStatus: String = "Disconnected",
    val wanIp: String = "—",
    val pppoeUsername: String = "—",
    val gatewayIp: String = "192.168.1.1",
    val detectedProfile: RouterProfileType = RouterProfileType.HUAWEI_HG531_V1,
    val tlsInfo: TlsProbeInfo = TlsProbeInfo(),
    val lastUpdatedEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class DslLineStats(
    val lineStatus: String = "—",
    val modulation: String = "—",
    val downstreamRateKbps: Int = 0,
    val upstreamRateKbps: Int = 0,
    val downstreamMaxRateKbps: Int = 0,
    val upstreamMaxRateKbps: Int = 0,
    val downstreamSnrDb: Double = 0.0,
    val upstreamSnrDb: Double = 0.0,
    val downstreamAttenuationDb: Double = 0.0,
    val upstreamAttenuationDb: Double = 0.0,
    val downstreamPowerDbm: Double = 0.0,
    val upstreamPowerDbm: Double = 0.0,
    val crcErrorsDown: Int = 0,
    val crcErrorsUp: Int = 0,
    val fecErrorsDown: Int = 0,
    val hecErrorsDown: Int = 0,
    val qualityVerdictAr: String = "اضغط فحص لقراءة حالة خط الـ DSL",
    val qualityScore: Int = 0
)

@Serializable
data class WifiConfig(
    val enabled: Boolean = true,
    val ssid: String = "",
    val password: String = "",
    val passwordMaskedByRouter: Boolean = false,
    val hidden: Boolean = false,
    val channel: Int = 6,
    val autoChannel: Boolean = true,
    val bandwidth: String = "20/40", // "20", "40", "20/40"
    val standard: String = "b/g/n",  // "b/g/n", "g/n", "n", "b/g"
    val txPowerPercent: Int = 100,   // 20, 40, 60, 80, 100
    val maxClients: Int = 32,
    val wmmEnabled: Boolean = true,
    val shortGuardInterval: Boolean = true,
    val apIsolation: Boolean = false,
    val securityMode: String = "11i", // "11i" (WPA2-PSK), "WPAand11i", "None"
    val encryption: String = "AESEncryption", // "AESEncryption", "TKIPandAESEncryption"
    val wpsEnabled: Boolean = false,
    val guestEnabled: Boolean = false,
    val guestSsid: String = ""
)

@Serializable
data class ConnectedDevice(
    val name: String,
    val ipAddress: String,
    val macAddress: String,
    val connectionType: String, // "Wi-Fi" or "LAN"
    val signalDbm: Int? = null,
    val leaseTimeRemaining: String = "—",
    val isBlocked: Boolean = false,
    val bandwidthLimitKbps: Int? = null,
    val isActive: Boolean = true
)

@Serializable
data class DnsConfig(
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "1.0.0.1",
    val dhcpEnabled: Boolean = true,
    val dhcpStartIp: String = "192.168.1.2",
    val dhcpEndIp: String = "192.168.1.254",
    val dhcpLeaseSeconds: Int = 86400
)

@Serializable
data class QosConfig(
    val enabled: Boolean = true,
    val preset: String = "balanced", // "balanced", "gaming", "streaming", "download"
    val upstreamLimitKbps: Int = 0,
    val downstreamLimitKbps: Int = 0
)

@Serializable
data class MacFilterConfig(
    val enabled: Boolean = false,
    val mode: String = "blacklist", // "blacklist" or "whitelist"
    val macAddresses: List<String> = emptyList()
)

@Serializable
data class DnsBenchmarkResult(
    val name: String,
    val primaryIp: String,
    val secondaryIp: String,
    val latencyMs: Long,
    val reachable: Boolean
)

@Serializable
data class ChannelRecommendation(
    val channel: Int,
    val networkCount: Int,
    val interferenceScore: Int, // 0..100 lower is better
    val isRecommended: Boolean = false
)

@Serializable
data class NetworkDiagnosticReport(
    val timestampMs: Long = System.currentTimeMillis(),
    val healthScore: Int = 0,
    val gatewayPingMs: Long = -1,
    val internetPingMs: Long = -1,
    val jitterMs: Long = -1,
    val estimatedDownloadMbps: Double = 0.0,
    val currentDnsWorking: Boolean = true,
    val tlsSummary: String = "",
    val dnsBenchmarks: List<DnsBenchmarkResult> = emptyList(),
    val channelAnalysis: List<ChannelRecommendation> = emptyList(),
    val recommendedChannel: Int = 6,
    val recommendedDns: String = "1.1.1.1",
    val issues: List<String> = emptyList(),
    val recommendations: List<String> = emptyList(),
    val summaryAr: String = ""
)

@Serializable
data class OptimizationResult(
    val success: Boolean,
    val appliedActions: List<String>,
    val skippedActions: List<String> = emptyList(),
    val message: String,
    val newHealthEstimate: Int = 0
)

@Serializable
data class RouterActionResult(
    val success: Boolean,
    val message: String,
    val rawDetails: String = ""
)

@Serializable
data class HttpLogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val method: String,
    val url: String,
    val statusCode: Int,
    val durationMs: Long,
    val engine: String,
    val note: String = ""
)

@Serializable
data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val toolCalls: List<String> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class McpServerState(
    val running: Boolean = false,
    val hostIp: String = "0.0.0.0",
    val port: Int = 8765,
    val authToken: String = "",
    val requestCount: Int = 0,
    val lastClient: String = "—",
    val recentLogs: List<String> = emptyList()
)

@Serializable
data class RouterCapabilities(
    val wifiSettings: Boolean = true,
    val adminPassword: Boolean = true,
    val dslStats: Boolean = true,
    val connectedDevices: Boolean = true,
    val macFilter: Boolean = true,
    val dnsSettings: Boolean = true,
    val qosSettings: Boolean = true,
    val reboot: Boolean = true,
    val guestWifi: Boolean = false,
    val rawConsole: Boolean = true
)
