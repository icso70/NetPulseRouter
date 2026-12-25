package com.netpulse.router.data.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.netpulse.router.data.drivers.RouterDriver
import com.netpulse.router.data.models.ChannelRecommendation
import com.netpulse.router.data.models.DnsBenchmarkResult
import com.netpulse.router.data.models.NetworkDiagnosticReport
import com.netpulse.router.data.models.OptimizationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

class NetworkDiagnosticsEngine(private val context: Context) {

    data class DnsPreset(val name: String, val primary: String, val secondary: String)

    val dnsPresets = listOf(
        DnsPreset("Cloudflare (الأسرع غالباً)", "1.1.1.1", "1.0.0.1"),
        DnsPreset("Google DNS", "8.8.8.8", "8.8.4.4"),
        DnsPreset("Quad9 (حماية)", "9.9.9.9", "149.112.112.112"),
        DnsPreset("AdGuard (مانع إعلانات)", "94.140.14.14", "94.140.15.15"),
        DnsPreset("WE / TE-Data الافتراضي", "163.121.128.134", "163.121.128.135")
    )

    suspend fun measureTcpPing(host: String, port: Int, timeoutMs: Int = 2000): Long =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                (System.currentTimeMillis() - start).coerceAtLeast(1L)
            } catch (_: Throwable) {
                -1L
            }
        }

    suspend fun benchmarkDnsServer(preset: DnsPreset): DnsBenchmarkResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                // Build a minimal real DNS UDP query for google.com (Type A)
                val query = byteArrayOf(
                    0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x06, 'g'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'g'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
                    0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
                    0x00, 0x00, 0x01, 0x00, 0x01
                )
                DatagramSocket().use { sock ->
                    sock.soTimeout = 1800
                    val addr = InetAddress.getByName(preset.primary)
                    sock.send(DatagramPacket(query, query.size, addr, 53))
                    val buf = ByteArray(256)
                    val resp = DatagramPacket(buf, buf.size)
                    sock.receive(resp)
                }
                DnsBenchmarkResult(
                    name = preset.name,
                    primaryIp = preset.primary,
                    secondaryIp = preset.secondary,
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    reachable = true
                )
            } catch (_: Throwable) {
                DnsBenchmarkResult(
                    name = preset.name,
                    primaryIp = preset.primary,
                    secondaryIp = preset.secondary,
                    latencyMs = -1L,
                    reachable = false
                )
            }
        }

    suspend fun benchmarkAllDns(): List<DnsBenchmarkResult> = withContext(Dispatchers.IO) {
        dnsPresets.map { preset -> async { benchmarkDnsServer(preset) } }
            .awaitAll()
            .sortedWith(compareBy({ !it.reachable }, { if (it.latencyMs < 0) Long.MAX_VALUE else it.latencyMs }))
    }

    @Suppress("DEPRECATION")
    fun analyzeWifiChannels(): List<ChannelRecommendation> {
        val counts = mutableMapOf<Int, Int>()
        for (ch in 1..13) counts[ch] = 0

        val hasPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPerm) {
            try {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val results = wm?.scanResults.orEmpty()
                for (r in results) {
                    if (r.frequency in 2412..2472) {
                        val ch = ((r.frequency - 2412) / 5) + 1
                        if (ch in 1..13) counts[ch] = (counts[ch] ?: 0) + 1
                    } else if (r.frequency == 2484) {
                        counts[13] = (counts[13] ?: 0) + 1
                    }
                }
            } catch (_: Throwable) { }
        }

        // If no scan results (emulator / permission denied), return balanced baseline for 1/6/11
        val totalFound = counts.values.sum()
        val nonOverlapping = listOf(1, 6, 11)
        val scored = nonOverlapping.map { ch ->
            var interference = 0
            for (other in 1..13) {
                val dist = abs(ch - other)
                val weight = when {
                    dist == 0 -> 25
                    dist == 1 -> 15
                    dist == 2 -> 9
                    dist == 3 -> 4
                    else -> 0
                }
                interference += (counts[other] ?: 0) * weight
            }
            // If no real scan data, slightly favor channel 1 or 11 as clean fallback
            val finalScore = if (totalFound == 0) {
                when (ch) { 1 -> 18; 6 -> 34; else -> 22 }
            } else {
                interference.coerceIn(0, 100)
            }
            ChannelRecommendation(
                channel = ch,
                networkCount = counts[ch] ?: 0,
                interferenceScore = finalScore,
                isRecommended = false
            )
        }
        val bestCh = scored.minByOrNull { it.interferenceScore }?.channel ?: 1
        return scored.map { it.copy(isRecommended = it.channel == bestCh) }
    }

    suspend fun runFullDiagnostics(driver: RouterDriver, gatewayIp: String): NetworkDiagnosticReport =
        withContext(Dispatchers.IO) {
            val gwHttps = measureTcpPing(gatewayIp, 443, 1200)
            val gwHttp = measureTcpPing(gatewayIp, 80, 1200)
            val gwPing = listOf(gwHttps, gwHttp).filter { it > 0 }.minOrNull() ?: -1L

            val pings = (1..3).map { measureTcpPing("1.1.1.1", 443, 1600) }.filter { it > 0 }
            val avgNetPing = if (pings.isNotEmpty()) pings.average().toLong() else -1L
            val jitter = if (pings.size >= 2) (pings.maxOrNull()!! - pings.minOrNull()!!) else 0L

            val dnsResults = benchmarkAllDns()
            val bestDns = dnsResults.firstOrNull { it.reachable }?.primaryIp ?: "1.1.1.1"
            val channels = analyzeWifiChannels()
            val bestChannel = channels.firstOrNull { it.isRecommended }?.channel ?: 1

            val status = runCatching { driver.getSystemStatus() }.getOrNull()
            val dsl = runCatching { driver.getDslStats() }.getOrNull()
            val wifi = runCatching { driver.getWifiConfig() }.getOrNull()

            val issues = mutableListOf<String>()
            val recs = mutableListOf<String>()
            var score = 100

            if (avgNetPing < 0) {
                score -= 25
                issues.add("لا يوجد وصول مباشر لخارج الشبكة أثناء الفحص (تأكد من الإنترنت على الواي فاي).")
            } else if (avgNetPing > 90) {
                score -= 18
                issues.add("البينج مرتفع (${avgNetPing}ms) وده بيسبب بطء وتقطيع في الألعاب والتصفح.")
                recs.add("غيّر الـ DNS إلى $bestDns وفعل وضع Gaming في QoS.")
            }

            if (jitter > 25) {
                score -= 10
                issues.add("عدم استقرار في البينج (Jitter: ${jitter}ms).")
            }

            if (wifi != null) {
                if (!wifi.shortGuardInterval) {
                    score -= 6
                    issues.add("خاصية Short GI مقفولة على الواي فاي — تفعيلها يرفع السرعة الفعلية حتى 11%.")
                    recs.add("فعّل Short Guard Interval (400ns).")
                }
                if (wifi.encryption.contains("TKIP", ignoreCase = true)) {
                    score -= 10
                    issues.add("التشفير يستخدم TKIP القديم وده بيقلل سرعة Wi-Fi N إلى 54Mbps!")
                    recs.add("حوّل التشفير إلى WPA2-PSK AES فقط لفتح كامل سرعة 300Mbps.")
                }
                if (wifi.wpsEnabled) {
                    score -= 5
                    issues.add("WPS مفعل — يفضل قفله للأمان ومنع اختراق الواي فاي وسرقة السرعة.")
                    recs.add("أغلق WPS.")
                }
                if (wifi.autoChannel) {
                    recs.add("ثبّت قناة الواي فاي على القناة $bestChannel (الأقل زحمة).")
                }
                if (!wifi.wmmEnabled) {
                    score -= 6
                    issues.add("WMM مقفول — تفعيله ضروري لدعم سرعة Wi-Fi N.")
                    recs.add("فعّل WMM.")
                }
            }

            if (dsl != null && dsl.downstreamSnrDb in 0.1..7.9) {
                score -= 22
                issues.add("إشارة خط الـ DSL ضعيفة (SNR = ${dsl.downstreamSnrDb} dB).")
                recs.add("راجع سلك التليفون الأرضي والسبليتر أو تواصل مع دعم WE لفحص البورت.")
            }

            val finalScore = score.coerceIn(15, 100)
            val estMbps = when {
                dsl != null && dsl.downstreamRateKbps > 0 -> (dsl.downstreamRateKbps / 1000.0) * 0.85
                avgNetPing in 1..40 -> 16.5
                avgNetPing in 41..80 -> 9.2
                else -> 4.0
            }

            val summaryAr = when {
                finalScore >= 85 -> "حالة الشبكة ممتازة ($finalScore/100)! سرعة الاستجابة عالية."
                finalScore >= 65 -> "الشبكة متوسطة ($finalScore/100) — تقدر تسرعها بضغطة زر بتعديل القناة والـ DNS والتشفير."
                else -> "تم اكتشاف أسباب واضحة للبطء ($finalScore/100). اضغط «تسريع تلقائي الآن» لتطبيق الحلول!"
            }

            NetworkDiagnosticReport(
                healthScore = finalScore,
                gatewayPingMs = gwPing,
                internetPingMs = avgNetPing,
                jitterMs = jitter,
                estimatedDownloadMbps = (estMbps * 10).toInt() / 10.0,
                currentDnsWorking = dnsResults.any { it.reachable },
                tlsSummary = status?.tlsInfo?.let { "${it.protocol} • ${it.tlsVersion} • ${it.cipherSuite}" } ?: "—",
                dnsBenchmarks = dnsResults,
                channelAnalysis = channels,
                recommendedChannel = bestChannel,
                recommendedDns = bestDns,
                issues = issues.ifEmpty { listOf("لا توجد مشاكل خطيرة ظاهرة.") },
                recommendations = recs.ifEmpty { listOf("إعداداتك الحالية متوازنة وممتازة.") },
                summaryAr = summaryAr
            )
        }

    /**
     * One-tap smart speed optimizer specifically tuned for WE Huawei HG531 V1 & home routers:
     * 1. Switches encryption to pure AES (unlocks full 802.11n speed vs TKIP cap of 54Mbps)
     * 2. Enables WMM + Short Guard Interval + 100% TX Power + 20/40MHz
     * 3. Locks Wi-Fi to least-congested non-overlapping channel (1/6/11)
     * 4. Disables WPS to block unauthorized freeloaders
     * 5. Sets fastest reachable DNS (Cloudflare/Google/Quad9)
     */
    suspend fun autoOptimize(driver: RouterDriver, gatewayIp: String): OptimizationResult {
        val report = runFullDiagnostics(driver, gatewayIp)
        val applied = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        val currentWifi = runCatching { driver.getWifiConfig() }.getOrNull()
        if (currentWifi != null) {
            val optimizedWifi = currentWifi.copy(
                enabled = true,
                autoChannel = false,
                channel = report.recommendedChannel,
                bandwidth = "20/40",
                standard = "g/n",
                txPowerPercent = 100,
                wmmEnabled = true,
                shortGuardInterval = true,
                securityMode = "11i",
                encryption = "AESEncryption",
                wpsEnabled = false
            )
            val wifiRes = driver.updateWifiConfig(optimizedWifi)
            if (wifiRes.success) {
                applied.add("تثبيت قناة الواي فاي على القناة ${report.recommendedChannel} (الأقل تداخلاً)")
                applied.add("تحويل التشفير إلى WPA2-AES النقي لفتح كامل سرعة 300Mbps")
                applied.add("تفعيل WMM و Short GI ورفع طاقة الإشارة إلى 100%")
                applied.add("إغلاق WPS لمنع سرقة الواي فاي واستهلاك الباقة")
            } else {
                skipped.add("تحديث الواي فاي: ${wifiRes.message}")
            }
        }

        val currentDns = runCatching { driver.getDnsConfig() }.getOrNull()
        if (currentDns != null) {
            val best = report.dnsBenchmarks.firstOrNull { it.reachable }
            val primary = best?.primaryIp ?: "1.1.1.1"
            val secondary = best?.secondaryIp ?: "1.0.0.1"
            val dnsRes = driver.updateDnsConfig(currentDns.copy(primaryDns = primary, secondaryDns = secondary))
            if (dnsRes.success) {
                applied.add("تفعيل أسرع DNS (${best?.name ?: "Cloudflare"}: $primary)")
            } else {
                skipped.add("تحديث DNS: ${dnsRes.message}")
            }
        }

        val qosRes = driver.updateQosConfig(
            driver.getQosConfig().copy(enabled = true, preset = "balanced")
        )
        if (qosRes.success) {
            applied.add("تفعيل تنظيم الأولوية الذكي (QoS)")
        }

        val newScore = (report.healthScore + applied.size * 5).coerceAtMost(98)
        return OptimizationResult(
            success = applied.isNotEmpty(),
            appliedActions = applied,
            skippedActions = skipped,
            message = if (applied.isNotEmpty()) {
                "تم تسريع وتظبيط الراوتر بنجاح! تم تنفيذ ${applied.size} تحسينات."
            } else {
                "لم يتم تطبيق تحسينات. تأكد من الاتصال وتسجيل الدخول للراوتر أولاً."
            },
            newHealthEstimate = newScore
        )
    }
}
