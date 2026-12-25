package com.netpulse.router.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.router.ui.MainUiState
import com.netpulse.router.ui.components.BarMeter
import com.netpulse.router.ui.components.GlassCard
import com.netpulse.router.ui.components.HealthScoreGauge
import com.netpulse.router.ui.components.MetricMiniCard
import com.netpulse.router.ui.components.SectionTitle
import com.netpulse.router.ui.components.StatusPill
import com.netpulse.router.ui.theme.NetPulseColors
import com.netpulse.router.util.QrCodeUtils

@Composable
fun DashboardScreen(
    state: MainUiState,
    onRefresh: () -> Unit,
    onDiagnose: () -> Unit,
    onAutoOptimize: () -> Unit,
    onReboot: () -> Unit,
    onSwitchDemo: () -> Unit,
    onGoToSystem: () -> Unit,
    onGoToWifi: () -> Unit
) {
    val ar = state.isArabic
    val st = state.status
    val dsl = state.dslStats
    val diag = state.diagnostics
    val healthScore = diag?.healthScore ?: if (dsl.qualityScore > 0) dsl.qualityScore else if (st.connected) 78 else 0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        if (st.isDemo) {
            item {
                GlassCard(
                    borderColor = NetPulseColors.Amber.copy(alpha = 0.6f),
                    containerColor = NetPulseColors.Amber.copy(alpha = 0.1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Warning, null, tint = NetPulseColors.Amber)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (ar) "وضع التجربة نشط (محاكاة)" else "Demo Simulation Active",
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.Amber
                            )
                            Text(
                                if (ar) "البيانات للعرض فقط. اربط راوترك الحقيقي HG531 V1 من تبويب النظام." else "Sample data only. Connect your real HG531 V1 in System tab.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FilledTonalButton(onClick = onGoToSystem) {
                            Text(if (ar) "ربط" else "Connect")
                        }
                    }
                }
            }
        }

        // Hero Connection Card
        item {
            GlassCard(
                borderColor = if (st.connected) NetPulseColors.Teal.copy(alpha = 0.45f) else NetPulseColors.Coral.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(NetPulseColors.Teal.copy(alpha = 0.25f), NetPulseColors.Sky.copy(alpha = 0.25f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Router, null, tint = NetPulseColors.Teal, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                st.modelName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                "${st.gatewayIp} • ${st.manufacturer}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusPill(
                        text = if (st.connected) (if (ar) "متصل" else "Online") else (if (ar) "غير متصل" else "Offline"),
                        color = if (st.connected) NetPulseColors.Teal else NetPulseColors.Coral
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Legacy TLS proof badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Security, null, tint = NetPulseColors.Sky, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ar) "محرك التوافق مع الراوترات القديمة (بديل UC Browser)" else "Legacy TLS Engine (No Old Browser Needed)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = NetPulseColors.Sky
                        )
                        Text(
                            "${st.tlsInfo.protocol} • ${st.tlsInfo.tlsVersion} • ${if (st.tlsInfo.usedBouncyCastleFallback) "BouncyCastle Legacy" else "Standard TLS"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniCard(
                        label = if (ar) "المدة" else "Uptime",
                        value = QrCodeUtils.formatUptime(st.uptimeSeconds),
                        accent = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        label = if (ar) "IP الخارجي" else "WAN IP",
                        value = st.wanIp.take(15),
                        accent = NetPulseColors.Sky,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!st.connected) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onGoToSystem, modifier = Modifier.weight(1f)) {
                            Text(if (ar) "إعداد الاتصال" else "Configure")
                        }
                        OutlinedButton(onClick = onSwitchDemo, modifier = Modifier.weight(1f)) {
                            Text(if (ar) "تجربة فورية" else "Try Demo")
                        }
                    }
                }
            }
        }

        // Health Gauge & Turbo Optimize Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HealthScoreGauge(
                        score = healthScore,
                        label = if (ar) "مؤشر السرعة" else "Health"
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "تسريع وتظبيط الراوتر" else "Speed Optimizer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            diag?.summaryAr ?: if (ar) "اضغط فحص لمعرفة سبب البطء أو تسريع تلقائي لضبط القناة وDNS وAES فوراً." else "Diagnose lag or apply 1-tap WiFi & DNS speed tuning.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onAutoOptimize,
                            enabled = !state.isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Teal, contentColor = Color(0xFF04221D)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (ar) "تسريع تلقائي الآن" else "Turbo Optimize", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Quick Actions Grid
        item {
            SectionTitle(if (ar) "إجراءات سريعة" else "Quick Actions", Icons.Rounded.Speed)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionTile(
                    icon = Icons.Rounded.NetworkCheck,
                    label = if (ar) "فحص شامل" else "Diagnose",
                    tint = NetPulseColors.Sky,
                    onClick = onDiagnose,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Wifi,
                    label = if (ar) "الواي فاي" else "WiFi",
                    tint = NetPulseColors.Teal,
                    onClick = onGoToWifi,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Refresh,
                    label = if (ar) "تحديث" else "Refresh",
                    tint = NetPulseColors.Indigo,
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.RestartAlt,
                    label = if (ar) "ريستارت" else "Reboot",
                    tint = NetPulseColors.Coral,
                    onClick = onReboot,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // DSL Line Summary
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "سرعة خط الـ DSL (WE)" else "DSL Line Telemetry",
                    Icons.Rounded.Speed,
                    subtitle = dsl.modulation
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniCard(
                        label = if (ar) "التحميل" else "Downstream",
                        value = if (dsl.downstreamRateKbps > 0) String.format("%.1f", dsl.downstreamRateKbps / 1000.0) else "—",
                        unit = "Mbps",
                        accent = NetPulseColors.Teal,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        label = if (ar) "الرفع" else "Upstream",
                        value = if (dsl.upstreamRateKbps > 0) String.format("%.1f", dsl.upstreamRateKbps / 1000.0) else "—",
                        unit = "Mbps",
                        accent = NetPulseColors.Sky,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        label = "SNR",
                        value = if (dsl.downstreamSnrDb > 0) String.format("%.1f", dsl.downstreamSnrDb) else "—",
                        unit = "dB",
                        accent = if (dsl.downstreamSnrDb >= 10) NetPulseColors.Teal else NetPulseColors.Amber,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    dsl.qualityVerdictAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // DNS & Channel Diagnostics Results
        if (diag != null) {
            item {
                GlassCard {
                    SectionTitle(
                        if (ar) "نتائج فحص DNS والقنوات" else "DNS & Channel Report",
                        Icons.Rounded.Dns,
                        subtitle = if (ar) "Ping: ${diag.internetPingMs}ms • Jitter: ${diag.jitterMs}ms" else "Ping: ${diag.internetPingMs}ms • Jitter: ${diag.jitterMs}ms"
                    )
                    Spacer(Modifier.height(10.dp))
                    diag.dnsBenchmarks.take(4).forEach { bench ->
                        BarMeter(
                            label = "${bench.name} (${bench.primaryIp})",
                            valueText = if (bench.reachable) "${bench.latencyMs} ms" else (if (ar) "غير متاح" else "N/A"),
                            progress = if (bench.reachable) (1f - (bench.latencyMs / 250f)).coerceIn(0.12f, 1f) else 0.04f,
                            color = if (bench.primaryIp == diag.recommendedDns) NetPulseColors.Teal else NetPulseColors.Sky
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (ar) "ازدحام قنوات الواي فاي (الأفضل: قناة ${diag.recommendedChannel})" else "WiFi Channel Congestion (Best: CH ${diag.recommendedChannel})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    diag.channelAnalysis.forEach { ch ->
                        BarMeter(
                            label = (if (ar) "قناة ${ch.channel}" else "Channel ${ch.channel}") + if (ch.isRecommended) (if (ar) " ★ الأفضل" else " ★ Best") else "",
                            valueText = "${ch.interferenceScore}% ${if (ar) "تداخل" else "load"}",
                            progress = (ch.interferenceScore / 100f).coerceAtLeast(0.08f),
                            color = if (ch.isRecommended) NetPulseColors.Teal else NetPulseColors.Amber
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            item {
                GlassCard {
                    SectionTitle(if (ar) "المشاكل والتوصيات" else "Issues & Recommendations", Icons.Rounded.CheckCircle)
                    Spacer(Modifier.height(6.dp))
                    diag.issues.forEach { issue ->
                        Text("• $issue", style = MaterialTheme.typography.bodySmall, color = NetPulseColors.Amber)
                        Spacer(Modifier.height(4.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    diag.recommendations.forEach { rec ->
                        Text("✓ $rec", style = MaterialTheme.typography.bodySmall, color = NetPulseColors.Teal)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(74.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
