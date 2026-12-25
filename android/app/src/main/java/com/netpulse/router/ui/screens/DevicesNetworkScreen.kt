package com.netpulse.router.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.router.data.models.DnsConfig
import com.netpulse.router.data.models.QosConfig
import com.netpulse.router.ui.MainUiState
import com.netpulse.router.ui.components.GlassCard
import com.netpulse.router.ui.components.SectionTitle
import com.netpulse.router.ui.components.StatusPill
import com.netpulse.router.ui.theme.NetPulseColors

@Composable
fun DevicesNetworkScreen(
    state: MainUiState,
    onToggleBlock: (mac: String, blocked: Boolean) -> Unit,
    onSaveDns: (DnsConfig) -> Unit,
    onSaveQos: (QosConfig) -> Unit,
    onRefresh: () -> Unit
) {
    val ar = state.isArabic
    var primaryDns by remember { mutableStateOf(state.dnsConfig.primaryDns) }
    var secondaryDns by remember { mutableStateOf(state.dnsConfig.secondaryDns) }
    var manualMac by remember { mutableStateOf("") }
    var qosEnabled by remember { mutableStateOf(state.qosConfig.enabled) }
    var qosPreset by remember { mutableStateOf(state.qosConfig.preset) }

    LaunchedEffect(state.dnsConfig) {
        primaryDns = state.dnsConfig.primaryDns
        secondaryDns = state.dnsConfig.secondaryDns
    }
    LaunchedEffect(state.qosConfig) {
        qosEnabled = state.qosConfig.enabled
        qosPreset = state.qosConfig.preset
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    SectionTitle(
                        if (ar) "الأجهزة المتصلة (${state.devices.size})" else "Connected Devices (${state.devices.size})",
                        Icons.Rounded.Devices
                    )
                }
                FilledTonalButton(onClick = onRefresh) {
                    Text(if (ar) "تحديث" else "Refresh")
                }
            }
        }

        if (state.devices.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        if (ar) "لا توجد أجهزة محمّلة حالياً. سجل الدخول للراوتر أو اضغط تحديث." else "No devices loaded yet. Log in to router and tap Refresh.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(state.devices, key = { it.macAddress }) { dev ->
                GlassCard(
                    borderColor = if (dev.isBlocked) NetPulseColors.Coral.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                if (dev.connectionType.equals("LAN", true)) Icons.Rounded.Lan else Icons.Rounded.Wifi,
                                null,
                                tint = if (dev.isBlocked) NetPulseColors.Coral else NetPulseColors.Sky,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(dev.name, fontWeight = FontWeight.Bold)
                                Text(
                                    "${dev.ipAddress} • ${dev.macAddress}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    StatusPill(dev.connectionType, NetPulseColors.Sky)
                                    if (dev.signalDbm != null) {
                                        StatusPill("${dev.signalDbm} dBm", if (dev.signalDbm >= -65) NetPulseColors.Teal else NetPulseColors.Amber)
                                    }
                                    if (dev.isBlocked) {
                                        StatusPill(if (ar) "محظور" else "Blocked", NetPulseColors.Coral)
                                    }
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = { onToggleBlock(dev.macAddress, !dev.isBlocked) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (dev.isBlocked) NetPulseColors.Teal.copy(alpha = 0.18f) else NetPulseColors.Coral.copy(alpha = 0.18f),
                                contentColor = if (dev.isBlocked) NetPulseColors.Teal else NetPulseColors.Coral
                            )
                        ) {
                            Icon(
                                if (dev.isBlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (dev.isBlocked) (if (ar) "سماح" else "Allow") else (if (ar) "حظر" else "Block"))
                        }
                    }
                }
            }
        }

        // Manual MAC Block
        item {
            GlassCard {
                SectionTitle(if (ar) "حظر جهاز بالـ MAC" else "Block Device by MAC", Icons.Rounded.Block)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manualMac,
                        onValueChange = { manualMac = it },
                        label = { Text("AA:BB:CC:DD:EE:FF") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (manualMac.isNotBlank()) {
                                onToggleBlock(manualMac.trim(), true)
                                manualMac = ""
                            }
                        }
                    ) {
                        Text(if (ar) "حظر" else "Block")
                    }
                }
            }
        }

        // DNS Optimizer
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "مسرّع الـ DNS والـ DHCP" else "DNS & DHCP Optimizer",
                    Icons.Rounded.Dns,
                    subtitle = if (ar) "تغيير الـ DNS بيفتح المواقع أسرع ويقلل التقطيع" else "Faster DNS reduces page load & lag"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    DnsPresetChip("Cloudflare", "1.1.1.1", "1.0.0.1", primaryDns) { p, s -> primaryDns = p; secondaryDns = s }
                    DnsPresetChip("Google", "8.8.8.8", "8.8.4.4", primaryDns) { p, s -> primaryDns = p; secondaryDns = s }
                    DnsPresetChip("AdGuard", "94.140.14.14", "94.140.15.15", primaryDns) { p, s -> primaryDns = p; secondaryDns = s }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DnsPresetChip("Quad9", "9.9.9.9", "149.112.112.112", primaryDns) { p, s -> primaryDns = p; secondaryDns = s }
                    DnsPresetChip("WE Default", "163.121.128.134", "163.121.128.135", primaryDns) { p, s -> primaryDns = p; secondaryDns = s }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = primaryDns,
                        onValueChange = { primaryDns = it },
                        label = { Text("Primary DNS") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = secondaryDns,
                        onValueChange = { secondaryDns = it },
                        label = { Text("Secondary DNS") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onSaveDns(state.dnsConfig.copy(primaryDns = primaryDns.trim(), secondaryDns = secondaryDns.trim())) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Teal, contentColor = Color(0xFF04221D))
                ) {
                    Text(if (ar) "تطبيق DNS على الراوتر" else "Apply DNS to Router", fontWeight = FontWeight.Bold)
                }
            }
        }

        // QoS Presets
        item {
            GlassCard {
                SectionTitle(if (ar) "أولوية السرعة (QoS)" else "QoS Priority Presets", Icons.Rounded.Speed)
                SettingSwitchRow(
                    label = if (ar) "تفعيل QoS لتوزيع السرعة بذكاء" else "Enable QoS Smart Bandwidth",
                    checked = qosEnabled,
                    onCheckedChange = { qosEnabled = it }
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        "balanced" to (if (ar) "متوازن" else "Balanced"),
                        "gaming" to (if (ar) "ألعاب 🎮" else "Gaming"),
                        "streaming" to (if (ar) "فيديو 🎬" else "Streaming"),
                        "download" to (if (ar) "تحميل ⬇️" else "Download")
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = qosPreset == key,
                            onClick = { qosPreset = key },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onSaveQos(QosConfig(enabled = qosEnabled, preset = qosPreset)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (ar) "حفظ وضع QoS" else "Save QoS Mode")
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun DnsPresetChip(
    label: String,
    primary: String,
    secondary: String,
    selectedPrimary: String,
    onSelect: (String, String) -> Unit
) {
    FilterChip(
        selected = selectedPrimary == primary,
        onClick = { onSelect(primary, secondary) },
        label = { Text(label, maxLines = 1) }
    )
}
