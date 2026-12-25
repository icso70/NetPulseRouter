package com.netpulse.router.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import com.netpulse.router.ui.MainUiState
import com.netpulse.router.ui.components.GlassCard
import com.netpulse.router.ui.components.MetricMiniCard
import com.netpulse.router.ui.components.SectionTitle
import com.netpulse.router.ui.theme.NetPulseColors

@Composable
fun SystemScreen(
    state: MainUiState,
    onConnect: (RouterConnectionConfig) -> Unit,
    onAutoDetect: () -> Unit,
    onChangeAdmin: (currentPass: String, newUser: String, newPass: String) -> Unit,
    onReboot: () -> Unit,
    onReconnectDsl: () -> Unit,
    onFetchRaw: (String) -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit
) {
    val ar = state.isArabic
    val cfg = state.connectionConfig

    var host by remember(cfg.host) { mutableStateOf(cfg.host) }
    var username by remember(cfg.username) { mutableStateOf(cfg.username) }
    var password by remember(cfg.password) { mutableStateOf(cfg.password) }
    var profile by remember(cfg.profile) { mutableStateOf(cfg.profile) }
    var preferHttps by remember(cfg.preferHttps) { mutableStateOf(cfg.preferHttps) }
    var forceLegacy by remember(cfg.forceLegacyTls) { mutableStateOf(cfg.forceLegacyTls) }

    var curAdminPass by remember { mutableStateOf("") }
    var newAdminUser by remember { mutableStateOf(cfg.username) }
    var newAdminPass by remember { mutableStateOf("") }
    var rawPath by remember { mutableStateOf("/html/status/dslinfo.asp") }
    var showRebootConfirm by remember { mutableStateOf(false) }

    if (showRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showRebootConfirm = false },
            title = { Text(if (ar) "تأكيد إعادة التشغيل" else "Confirm Reboot") },
            text = { Text(if (ar) "هل أنت متأكد من إعادة تشغيل الراوتر؟ سيفصل الإنترنت حوالي دقيقة." else "Reboot the router now? Internet will disconnect for ~1 minute.") },
            confirmButton = {
                Button(
                    onClick = { showRebootConfirm = false; onReboot() },
                    colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Coral)
                ) { Text(if (ar) "إعادة تشغيل" else "Reboot") }
            },
            dismissButton = {
                TextButton(onClick = { showRebootConfirm = false }) { Text(if (ar) "إلغاء" else "Cancel") }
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

        // Router Connection & Profile Card
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "الاتصال بالراوتر (قديم أو جديد)" else "Router Connection Profile",
                    Icons.Rounded.Router,
                    subtitle = if (ar) "يدعم WE HG531 V1 عبر BouncyCastle TLS بدون متصفح قديم" else "Legacy TLS 1.0/1.1 + Modern API"
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RouterProfileType.entries.forEach { p ->
                        FilterChip(
                            selected = profile == p,
                            onClick = { profile = p },
                            label = { Text(if (ar) p.displayNameAr else p.displayNameEn, maxLines = 1) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(if (ar) "عنوان الراوتر (IP)" else "Router IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(if (ar) "اسم المستخدم" else "Username") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(if (ar) "كلمة سر الأدمن" else "Admin Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                SettingSwitchRow(
                    label = if (ar) "تفضيل HTTPS (مع التحويل التلقائي لـ HTTP)" else "Prefer HTTPS (auto fallback to HTTP)",
                    checked = preferHttps,
                    onCheckedChange = { preferHttps = it }
                )
                SettingSwitchRow(
                    label = if (ar) "تفعيل محرك TLS القديم (ضروري لـ HG531 V1)" else "Enable Legacy TLS 1.0/1.1 (BouncyCastle)",
                    checked = forceLegacy,
                    onCheckedChange = { forceLegacy = it }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onConnect(
                                cfg.copy(
                                    host = host.trim(),
                                    username = username.trim(),
                                    password = password,
                                    profile = profile,
                                    preferHttps = preferHttps,
                                    forceLegacyTls = forceLegacy
                                )
                            )
                        },
                        enabled = !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Teal, contentColor = Color(0xFF04221D)),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Icon(Icons.Rounded.Login, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "اتصال ودخول" else "Connect & Login", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onAutoDetect, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ar) "كشف تلقائي" else "Detect")
                    }
                }
            }
        }

        // Admin Credentials Changer
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "تغيير يوزر وباسورد صفحة الراوتر" else "Change Admin Credentials",
                    Icons.Rounded.AdminPanelSettings
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = curAdminPass,
                    onValueChange = { curAdminPass = it },
                    label = { Text(if (ar) "كلمة سر الأدمن الحالية" else "Current Admin Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newAdminUser,
                        onValueChange = { newAdminUser = it },
                        label = { Text(if (ar) "اليوزر الجديد" else "New Username") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = newAdminPass,
                        onValueChange = { newAdminPass = it },
                        label = { Text(if (ar) "الباسورد الجديد" else "New Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onChangeAdmin(curAdminPass, newAdminUser.trim(), newAdminPass) },
                    enabled = newAdminPass.isNotBlank() && !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (ar) "تحديث بيانات دخول الأدمن" else "Update Admin Login")
                }
            }
        }

        // Full DSL Line Info
        item {
            val dsl = state.dslStats
            GlassCard {
                SectionTitle(if (ar) "بيانات خط الـ DSL التفصيلية" else "Full DSL Line Stats", Icons.Rounded.Speed, subtitle = dsl.lineStatus)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniCard("Down SNR", "${dsl.downstreamSnrDb}", "dB", NetPulseColors.Teal, Modifier.weight(1f))
                    MetricMiniCard("Up SNR", "${dsl.upstreamSnrDb}", "dB", NetPulseColors.Sky, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniCard("Down Att", "${dsl.downstreamAttenuationDb}", "dB", NetPulseColors.Amber, Modifier.weight(1f))
                    MetricMiniCard("Up Att", "${dsl.upstreamAttenuationDb}", "dB", NetPulseColors.Amber, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricMiniCard("Max Down", "${dsl.downstreamMaxRateKbps / 1000.0}", "Mbps", NetPulseColors.Indigo, Modifier.weight(1f))
                    MetricMiniCard("CRC Err", "${dsl.crcErrorsDown}", "", if (dsl.crcErrorsDown > 200) NetPulseColors.Coral else NetPulseColors.Teal, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(dsl.qualityVerdictAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Reboot & Reconnect
        item {
            GlassCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { showRebootConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Coral, contentColor = Color.White),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "إعادة تشغيل" else "Reboot")
                    }
                    OutlinedButton(onClick = onReconnectDsl, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "تنشيط DSL" else "Reconnect")
                    }
                }
            }
        }

        // App Preferences (Language / Theme)
        item {
            GlassCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onToggleLanguage, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Language, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ar) "English" else "العربية")
                    }
                    OutlinedButton(onClick = onToggleTheme, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.DarkMode, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isDarkTheme) (if (ar) "فاتح" else "Light") else (if (ar) "داكن" else "Dark"))
                    }
                }
            }
        }

        // Native Raw Endpoint & TLS Log Inspector (No WebView!)
        item {
            GlassCard {
                SectionTitle(
                    if (ar) "فاحص الطلبات والـ TLS الخام" else "Raw Endpoint & TLS Inspector",
                    Icons.Rounded.BugReport,
                    subtitle = if (ar) "للمطورين — بدون صفحات ويب" else "Native protocol debug log"
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rawPath,
                        onValueChange = { rawPath = it },
                        label = { Text("Endpoint") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onFetchRaw(rawPath.trim()) }) {
                        Text("GET")
                    }
                }
                if (state.rawConsoleOutput.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .padding(10.dp)
                    ) {
                        Text(
                            state.rawConsoleOutput.take(900),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                }
                if (state.httpLogs.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    state.httpLogs.take(6).forEach { log ->
                        Text(
                            "[${log.engine}] ${log.method} ${log.url} -> ${log.statusCode} (${log.durationMs}ms)",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = if (log.statusCode in 200..399) NetPulseColors.Teal else NetPulseColors.Coral
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}
