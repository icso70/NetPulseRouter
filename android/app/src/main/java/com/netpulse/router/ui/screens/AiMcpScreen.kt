package com.netpulse.router.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.router.ui.MainUiState
import com.netpulse.router.ui.components.GlassCard
import com.netpulse.router.ui.components.SectionTitle
import com.netpulse.router.ui.components.StatusPill
import com.netpulse.router.ui.theme.NetPulseColors

@Composable
fun AiMcpScreen(
    state: MainUiState,
    mcpConfigJson: String,
    onSendAiMessage: (String) -> Unit,
    onSaveGeminiSettings: (apiKey: String, model: String) -> Unit,
    onToggleMcpServer: (Boolean) -> Unit,
    onUpdateMcpPort: (Int) -> Unit,
    onRegenerateToken: () -> Unit
) {
    val ar = state.isArabic
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var apiKey by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var modelName by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var showApiSettings by remember { mutableStateOf(false) }
    var portText by remember(state.mcpState.port) { mutableStateOf(state.mcpState.port.toString()) }
    var copiedHint by remember { mutableStateOf(false) }

    val mcp = state.mcpState

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        // MCP Bridge Server Card
        item {
            GlassCard(
                borderColor = if (mcp.running) NetPulseColors.Indigo.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Hub, null, tint = NetPulseColors.Indigo, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                if (ar) "خادم الربط MCP / API (Antigravity & Gemini)" else "MCP / REST Bridge Server",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                if (mcp.running) "http://${mcp.hostIp}:${mcp.port}/mcp" else (if (ar) "متوقف — اضغط تشغيل للربط" else "Stopped — tap Start to connect"),
                                style = MaterialTheme.typography.labelSmall,
                                color = NetPulseColors.Sky,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    StatusPill(
                        text = if (mcp.running) (if (ar) "يعمل" else "Live") else (if (ar) "متوقف" else "Off"),
                        color = if (mcp.running) NetPulseColors.Teal else NetPulseColors.Amber
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onToggleMcpServer(!mcp.running) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (mcp.running) NetPulseColors.Coral else NetPulseColors.Indigo,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (mcp.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (mcp.running) (if (ar) "إيقاف الخادم" else "Stop Server") else (if (ar) "تشغيل خادم MCP" else "Start MCP"))
                    }
                    OutlinedButton(
                        onClick = {
                            val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("NetPulse MCP Config", mcpConfigJson))
                            copiedHint = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedHint) (if (ar) "تم النسخ ✓" else "Copied ✓") else (if (ar) "نسخ إعداد MCP" else "Copy Config"))
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(if (ar) "المنفذ (Port)" else "Port") },
                        singleLine = true,
                        modifier = Modifier.weight(0.45f)
                    )
                    OutlinedButton(onClick = { portText.toIntOrNull()?.let(onUpdateMcpPort) }) {
                        Text(if (ar) "حفظ" else "Save")
                    }
                    OutlinedButton(onClick = onRegenerateToken) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Token")
                    }
                }

                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(10.dp)
                ) {
                    Text(
                        mcpConfigJson,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = NetPulseColors.Teal
                    )
                }

                if (mcp.recentLogs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (ar) "طلبات MCP الأخيرة (${mcp.requestCount}):" else "Recent MCP Requests (${mcp.requestCount}):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    mcp.recentLogs.take(4).forEach { log ->
                        Text(
                            log,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Gemini AI Assistant Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle(
                        if (ar) "المساعد الذكي (Gemini AI)" else "Gemini AI Network Engineer",
                        Icons.Rounded.AutoAwesome,
                        subtitle = if (state.geminiApiKey.isNotBlank()) "Gemini API متصل (${state.geminiModel})" else (if (ar) "يعمل محلياً — أو أضف Gemini Key" else "Local mode — add Gemini Key")
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { showApiSettings = !showApiSettings }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Key, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (ar) "إعداد مفتاح Gemini API Key" else "Configure Gemini API Key")
                }

                if (showApiSettings) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text("Model (e.g. gemini-2.5-flash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onSaveGeminiSettings(apiKey, modelName); showApiSettings = false },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (ar) "حفظ المفتاح" else "Save API Key")
                    }
                }

                Spacer(Modifier.height(10.dp))
                // Quick prompt chips
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickPrompts = if (ar) {
                        listOf("النت بطيء شيك على الراوتر", "سرّع وظبّط الواي فاي", "وريني الأجهزة المتصلة")
                    } else {
                        listOf("Check why internet is slow", "Optimize WiFi speed", "List connected devices")
                    }
                    quickPrompts.forEach { qp ->
                        AssistChip(
                            onClick = { onSendAiMessage(qp) },
                            label = { Text(qp, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.chatMessages.forEach { msg ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (msg.isUser) NetPulseColors.Indigo.copy(alpha = 0.25f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                                    )
                                    .padding(12.dp)
                            ) {
                                if (msg.toolCalls.isNotEmpty()) {
                                    Text(
                                        "⚙ ${msg.toolCalls.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NetPulseColors.Teal,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                                Text(msg.text, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (state.isAiThinking) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                if (ar) "جاري فحص الراوتر والتفكير…" else "Inspecting router & thinking…",
                                style = MaterialTheme.typography.labelSmall,
                                color = NetPulseColors.Teal
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        placeholder = { Text(if (ar) "اسأل أو اطلب أي تعديل في الراوتر…" else "Ask or command the router…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            if (prompt.isNotBlank()) {
                                onSendAiMessage(prompt)
                                prompt = ""
                            }
                        },
                        enabled = !state.isAiThinking
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = "Send")
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}
