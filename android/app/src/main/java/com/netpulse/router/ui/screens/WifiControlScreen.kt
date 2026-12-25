package com.netpulse.router.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.netpulse.router.data.models.WifiConfig
import com.netpulse.router.ui.MainUiState
import com.netpulse.router.ui.components.GlassCard
import com.netpulse.router.ui.components.SectionTitle
import com.netpulse.router.ui.theme.NetPulseColors
import com.netpulse.router.util.QrCodeUtils

@Composable
fun WifiControlScreen(
    state: MainUiState,
    onSaveWifi: (WifiConfig) -> Unit,
    onAutoOptimize: () -> Unit
) {
    val ar = state.isArabic
    val w = state.wifiConfig

    var enabled by remember { mutableStateOf(w.enabled) }
    var ssid by remember { mutableStateOf(w.ssid) }
    var password by remember { mutableStateOf(w.password) }
    var showPass by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(w.hidden) }
    var autoChannel by remember { mutableStateOf(w.autoChannel) }
    var channel by remember { mutableIntStateOf(w.channel) }
    var bandwidth by remember { mutableStateOf(w.bandwidth) }
    var standard by remember { mutableStateOf(w.standard) }
    var txPower by remember { mutableFloatStateOf(w.txPowerPercent.toFloat()) }
    var maxClients by remember { mutableFloatStateOf(w.maxClients.toFloat()) }
    var wmm by remember { mutableStateOf(w.wmmEnabled) }
    var shortGi by remember { mutableStateOf(w.shortGuardInterval) }
    var isolate by remember { mutableStateOf(w.apIsolation) }
    var aesOnly by remember { mutableStateOf(!w.encryption.contains("TKIP", ignoreCase = true)) }
    var wps by remember { mutableStateOf(w.wpsEnabled) }
    var showQr by remember { mutableStateOf(false) }

    LaunchedEffect(w) {
        enabled = w.enabled
        if (w.ssid.isNotBlank()) ssid = w.ssid
        if (w.password.isNotBlank() && w.password != "••••••••") password = w.password
        hidden = w.hidden
        autoChannel = w.autoChannel
        channel = w.channel
        bandwidth = w.bandwidth
        standard = w.standard
        txPower = w.txPowerPercent.toFloat()
        maxClients = w.maxClients.toFloat()
        wmm = w.wmmEnabled
        shortGi = w.shortGuardInterval
        isolate = w.apIsolation
        aesOnly = !w.encryption.contains("TKIP", ignoreCase = true)
        wps = w.wpsEnabled
    }

    if (showQr) {
        val qrBmp = remember(ssid, password, hidden) {
            QrCodeUtils.generateWifiQr(ssid, password, hidden, 512)
        }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text(if (ar) "مشاركة الواي فاي بـ QR" else "Share WiFi QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    if (qrBmp != null) {
                        Image(
                            bitmap = qrBmp.asImageBitmap(),
                            contentDescription = "WiFi QR",
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(ssid, fontWeight = FontWeight.Bold)
                    if (password.isBlank()) {
                        Text(
                            if (ar) "ملاحظة: راوتر HG531 يخفي الباسورد القديم (@1gv)Z<!) — اكتب الباسورد الجديد لتوليد QR صحيح." else "Enter password to include it in the QR code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NetPulseColors.Amber
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQr = false }) { Text(if (ar) "إغلاق" else "Close") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionTitle(
                        if (ar) "إعدادات شبكة الواي فاي" else "WiFi Network Settings",
                        Icons.Rounded.Wifi,
                        subtitle = if (enabled) (if (ar) "البث شغال" else "Radio On") else (if (ar) "مقفول" else "Radio Off")
                    )
                }
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    label = if (ar) "تشغيل بث الواي فاي" else "Enable WiFi Radio",
                    checked = enabled,
                    onCheckedChange = { enabled = it }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text(if (ar) "اسم الشبكة (SSID)" else "Network Name (SSID)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            if (w.passwordMaskedByRouter && password.isBlank()) {
                                if (ar) "كلمة سر جديدة (القديمة محمية من الراوتر)" else "New Password (masked by router)"
                            } else {
                                if (ar) "كلمة سر الواي فاي (WPA2)" else "WiFi Password (WPA2)"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showQr = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "رمز QR" else "QR Code")
                    }
                    OutlinedButton(onClick = onAutoOptimize, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "أسرع إعداد" else "Best Speed")
                    }
                }
                Spacer(Modifier.height(6.dp))
                SettingSwitchRow(
                    label = if (ar) "إخفاء الشبكة (Hide SSID)" else "Hide Network (SSID)",
                    checked = hidden,
                    onCheckedChange = { hidden = it }
                )
                SettingSwitchRow(
                    label = if (ar) "عزل الأجهزة عن بعضها (AP Isolation)" else "AP Isolation",
                    checked = isolate,
                    onCheckedChange = { isolate = it }
                )
            }
        }

        // Performance & Speed Tuning Card
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "تظبيط السرعة والقناة" else "Speed & Channel Tuning",
                    Icons.Rounded.Tune,
                    subtitle = if (ar) "الأهم لتسريع Huawei HG531 V1" else "Key tweaks for HG531 V1 speed"
                )
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    label = if (ar) "قناة تلقائية (Auto Channel)" else "Auto Channel",
                    checked = autoChannel,
                    onCheckedChange = { autoChannel = it }
                )
                if (!autoChannel) {
                    Text(
                        if (ar) "اختر القناة (الموصى بها: 1 أو 6 أو 11)" else "Select Channel (Recommended: 1, 6, 11)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..13).forEach { ch ->
                            FilterChip(
                                selected = channel == ch,
                                onClick = { channel = ch },
                                label = { Text(if (ch in listOf(1, 6, 11)) "$ch ★" else "$ch") }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(if (ar) "عرض القناة (Bandwidth)" else "Channel Bandwidth", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("20" to "20MHz", "40" to "40MHz", "20/40" to "20/40 Auto").forEach { (valKey, label) ->
                        FilterChip(
                            selected = bandwidth == valKey,
                            onClick = { bandwidth = valKey },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(if (ar) "وضع البث (Standard)" else "WiFi Mode", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("b/g/n", "g/n", "n").forEach { mode ->
                        FilterChip(
                            selected = standard == mode,
                            onClick = { standard = mode },
                            label = { Text("802.11 $mode") }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    if (ar) "قوة الإشارة (TX Power): ${txPower.toInt()}%" else "TX Power: ${txPower.toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = txPower,
                    onValueChange = { txPower = it },
                    valueRange = 20f..100f,
                    steps = 3
                )

                Text(
                    if (ar) "أقصى عدد أجهزة متصلة: ${maxClients.toInt()} جهاز" else "Max Connected Devices: ${maxClients.toInt()}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = maxClients,
                    onValueChange = { maxClients = it },
                    valueRange = 1f..32f
                )

                SettingSwitchRow(
                    label = if (ar) "تفعيل WMM (مهم لسرعة الفيديو والألعاب)" else "Enable WMM (QoS WiFi)",
                    checked = wmm,
                    onCheckedChange = { wmm = it }
                )
                SettingSwitchRow(
                    label = if (ar) "Short Guard Interval (زيادة سرعة حتى 11%)" else "Short GI (+11% throughput)",
                    checked = shortGi,
                    onCheckedChange = { shortGi = it }
                )
            }
        }

        // Security Card
        item {
            GlassCard {
                SectionTitle(if (ar) "الأمان والتشفير" else "Security & Encryption", Icons.Rounded.Lock)
                Spacer(Modifier.height(6.dp))
                SettingSwitchRow(
                    label = if (ar) "تشفير WPA2-AES فقط (يفتح سرعة 300Mbps)" else "WPA2-AES Only (Unlocks 300Mbps)",
                    checked = aesOnly,
                    onCheckedChange = { aesOnly = it }
                )
                SettingSwitchRow(
                    label = if (ar) "تشغيل WPS (يفضل قفله للأمان)" else "Enable WPS (Recommended Off)",
                    checked = wps,
                    onCheckedChange = { wps = it }
                )
            }
        }

        item {
            Button(
                onClick = {
                    onSaveWifi(
                        w.copy(
                            enabled = enabled,
                            ssid = ssid.trim(),
                            password = password,
                            hidden = hidden,
                            autoChannel = autoChannel,
                            channel = channel,
                            bandwidth = bandwidth,
                            standard = standard,
                            txPowerPercent = txPower.toInt(),
                            maxClients = maxClients.toInt(),
                            wmmEnabled = wmm,
                            shortGuardInterval = shortGi,
                            apIsolation = isolate,
                            securityMode = "11i",
                            encryption = if (aesOnly) "AESEncryption" else "TKIPandAESEncryption",
                            wpsEnabled = wps
                        )
                    )
                },
                enabled = !state.isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Teal, contentColor = Color(0xFF04221D)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Save, null)
                Spacer(Modifier.width(8.dp))
                Text(if (ar) "حفظ وتطبيق إعدادات الواي فاي" else "Save & Apply WiFi Settings", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
