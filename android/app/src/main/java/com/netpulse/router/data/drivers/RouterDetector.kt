package com.netpulse.router.data.drivers

import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import com.netpulse.router.data.network.RouterHttpClient

object RouterFactory {
    fun create(profile: RouterProfileType): RouterDriver = when (profile) {
        RouterProfileType.HUAWEI_HG531_V1 -> HuaweiHg531V1Driver()
        RouterProfileType.HUAWEI_MODERN -> HuaweiModernDriver()
        RouterProfileType.ZTE_ZXHN -> ZteRouterDriver()
        RouterProfileType.TP_LINK_GENERIC -> TpLinkGenericDriver()
        RouterProfileType.DEMO -> SmartDemoRouterDriver()
        RouterProfileType.AUTO -> HuaweiHg531V1Driver()
    }

    /**
     * Probes the target gateway and inspects headers/HTML fingerprints to detect
     * the exact router family (HG531 V1, Modern Huawei, ZTE ZXHN, or TP-Link/Generic).
     */
    suspend fun autoDetect(config: RouterConnectionConfig): Pair<RouterProfileType, String> {
        val http = RouterHttpClient(timeoutSeconds = 6, forceLegacyTls = true)
        val probe = http.probe(config.host, config.port, config.preferHttps)
        if (!probe.reachable) {
            return RouterProfileType.HUAWEI_HG531_V1 to "تعذر الوصول للراوتر على ${config.host} — تم إبقاء ملف HG531 V1 الافتراضي."
        }
        val port = config.port?.let { ":$it" } ?: ""
        val url = "${probe.protocol.lowercase()}://${config.host.trim()}$port/"
        val body = runCatching { http.get(url).body }.getOrDefault("")
        val lower = (body + " " + probe.serverHeader).lowercase()

        return when {
            lower.contains("hg531") || lower.contains("hg532") || lower.contains("challange") || lower.contains("atp-httpd") || lower.contains("index/login.cgi") ->
                RouterProfileType.HUAWEI_HG531_V1 to "تم اكتشاف راوتر قديم Huawei HG531 V1 (${probe.protocol}/${probe.tlsVersion})"
            lower.contains("dg8045") || lower.contains("hg630") || lower.contains("hg633") || lower.contains("csrf_param") || lower.contains("api/system/user_login") ->
                RouterProfileType.HUAWEI_MODERN to "تم اكتشاف راوتر Huawei حديث (${probe.protocol}/${probe.tlsVersion})"
            lower.contains("zxhn") || lower.contains("zte") || lower.contains("getpage.gch") || lower.contains("login.gch") ->
                RouterProfileType.ZTE_ZXHN to "تم اكتشاف راوتر ZTE ZXHN (${probe.protocol}/${probe.tlsVersion})"
            else ->
                RouterProfileType.TP_LINK_GENERIC to "تم اكتشاف راوتر عام (${probe.protocol}/${probe.tlsVersion})"
        }
    }
}
