package com.netpulse.router.ui

import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netpulse.router.NetPulseApp
import com.netpulse.router.data.drivers.RouterFactory
import com.netpulse.router.data.models.ChatMessage
import com.netpulse.router.data.models.ConnectedDevice
import com.netpulse.router.data.models.DnsConfig
import com.netpulse.router.data.models.DslLineStats
import com.netpulse.router.data.models.HttpLogEntry
import com.netpulse.router.data.models.MacFilterConfig
import com.netpulse.router.data.models.McpServerState
import com.netpulse.router.data.models.NetworkDiagnosticReport
import com.netpulse.router.data.models.QosConfig
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import com.netpulse.router.data.models.RouterSystemStatus
import com.netpulse.router.data.models.WifiConfig
import com.netpulse.router.data.server.LocalMcpServer
import com.netpulse.router.data.server.McpForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val isLoading: Boolean = false,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    val isArabic: Boolean = true,
    val isDarkTheme: Boolean = true,
    val connectionConfig: RouterConnectionConfig = RouterConnectionConfig(),
    val status: RouterSystemStatus = RouterSystemStatus(),
    val dslStats: DslLineStats = DslLineStats(),
    val wifiConfig: WifiConfig = WifiConfig(),
    val devices: List<ConnectedDevice> = emptyList(),
    val dnsConfig: DnsConfig = DnsConfig(),
    val qosConfig: QosConfig = QosConfig(),
    val macFilter: MacFilterConfig = MacFilterConfig(),
    val diagnostics: NetworkDiagnosticReport? = null,
    val httpLogs: List<HttpLogEntry> = emptyList(),
    val rawConsoleOutput: String = "",
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val chatMessages: List<ChatMessage> = listOf(
        ChatMessage(
            isUser = false,
            text = "أهلاً بك! أنا مساعد NetPulse الذكي. تقدر تكلمني وتقولي:\n• «النت بطيء شيك على الراوتر»\n• «سرّع وظبّط الواي فاي»\n• «وريني الأجهزة المتصلة»\nوكمان تقدر تربطني بـ Antigravity أو Gemini عن طريق خادم MCP بالأسفل!"
        )
    ),
    val isAiThinking: Boolean = false,
    val mcpState: McpServerState = McpServerState()
)

class RouterViewModel(private val app: NetPulseApp) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MainUiState(
            isArabic = app.prefs.isArabic,
            isDarkTheme = app.prefs.isDarkTheme,
            connectionConfig = app.connectionConfig,
            geminiApiKey = app.prefs.geminiApiKey,
            geminiModel = app.prefs.geminiModel,
            mcpState = app.mcpState.value
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            app.mcpState.collect { mcp ->
                _uiState.update { it.copy(mcpState = mcp) }
            }
        }
        viewModelScope.launch {
            app.mutationCounter.collect { cnt ->
                if (cnt > 0) refreshAll(silent = true)
            }
        }
        // Perform initial probe/refresh
        refreshAll(silent = true)
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private fun showBanner(msg: String, isError: Boolean = false) {
        _uiState.update { it.copy(bannerMessage = msg, bannerIsError = isError) }
    }

    fun toggleLanguage() {
        val next = !_uiState.value.isArabic
        app.prefs.isArabic = next
        _uiState.update { it.copy(isArabic = next) }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        app.prefs.isDarkTheme = next
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun updateConnectionConfig(cfg: RouterConnectionConfig) {
        _uiState.update { it.copy(connectionConfig = cfg) }
    }

    fun autoDetectRouter() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val (detected, msg) = RouterFactory.autoDetect(_uiState.value.connectionConfig)
            val newCfg = _uiState.value.connectionConfig.copy(profile = detected)
            app.switchDriver(newCfg)
            _uiState.update { it.copy(isLoading = false, connectionConfig = newCfg) }
            showBanner(msg, false)
            refreshAll(silent = true)
        }
    }

    fun connectAndLogin(cfg: RouterConnectionConfig = _uiState.value.connectionConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            app.switchDriver(cfg)
            val res = app.activeDriver.login(cfg)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    connectionConfig = cfg,
                    httpLogs = app.activeDriver.getHttpLogs()
                )
            }
            showBanner(res.message, !res.success)
            if (res.success) refreshAll(silent = true)
        }
    }

    fun switchToDemoMode() {
        val demoCfg = _uiState.value.connectionConfig.copy(profile = RouterProfileType.DEMO)
        connectAndLogin(demoCfg)
    }

    fun refreshAll(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isLoading = true) }
            val d = app.activeDriver
            val status = runCatching { d.getSystemStatus() }.getOrDefault(_uiState.value.status)
            val dsl = runCatching { d.getDslStats() }.getOrDefault(_uiState.value.dslStats)
            val wifi = runCatching { d.getWifiConfig() }.getOrDefault(_uiState.value.wifiConfig)
            val devs = runCatching { d.getConnectedDevices() }.getOrDefault(emptyList())
            val dns = runCatching { d.getDnsConfig() }.getOrDefault(_uiState.value.dnsConfig)
            val qos = runCatching { d.getQosConfig() }.getOrDefault(_uiState.value.qosConfig)
            val mac = runCatching { d.getMacFilter() }.getOrDefault(_uiState.value.macFilter)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    status = status,
                    dslStats = dsl,
                    wifiConfig = wifi,
                    devices = devs,
                    dnsConfig = dns,
                    qosConfig = qos,
                    macFilter = mac,
                    httpLogs = d.getHttpLogs()
                )
            }
            if (!silent) showBanner("تم تحديث بيانات الراوتر.")
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val report = app.diagnostics.runFullDiagnostics(app.activeDriver, app.connectionConfig.host)
            _uiState.update { it.copy(isLoading = false, diagnostics = report, httpLogs = app.activeDriver.getHttpLogs()) }
            showBanner(report.summaryAr, report.healthScore < 55)
        }
    }

    fun autoOptimizeSpeed() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.diagnostics.autoOptimize(app.activeDriver, app.connectionConfig.host)
            _uiState.update { it.copy(isLoading = false) }
            showBanner(
                res.message + if (res.appliedActions.isNotEmpty()) "\n• " + res.appliedActions.joinToString("\n• ") else "",
                !res.success
            )
            refreshAll(silent = true)
            runDiagnostics()
        }
    }

    fun saveWifi(wifi: WifiConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.updateWifiConfig(wifi)
            _uiState.update { it.copy(isLoading = false, wifiConfig = wifi, httpLogs = app.activeDriver.getHttpLogs()) }
            showBanner(res.message, !res.success)
        }
    }

    fun toggleDeviceBlocked(mac: String, blocked: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.setDeviceBlocked(mac, blocked)
            val devs = runCatching { app.activeDriver.getConnectedDevices() }.getOrDefault(_uiState.value.devices)
            val filter = runCatching { app.activeDriver.getMacFilter() }.getOrDefault(_uiState.value.macFilter)
            _uiState.update { it.copy(isLoading = false, devices = devs, macFilter = filter) }
            showBanner(res.message, !res.success)
        }
    }

    fun saveMacFilter(filter: MacFilterConfig) {
        viewModelScope.launch {
            val res = app.activeDriver.updateMacFilter(filter)
            _uiState.update { it.copy(macFilter = filter) }
            showBanner(res.message, !res.success)
        }
    }

    fun saveDns(dns: DnsConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.updateDnsConfig(dns)
            _uiState.update { it.copy(isLoading = false, dnsConfig = dns) }
            showBanner(res.message, !res.success)
        }
    }

    fun saveQos(qos: QosConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.updateQosConfig(qos)
            _uiState.update { it.copy(isLoading = false, qosConfig = qos) }
            showBanner(res.message, !res.success)
        }
    }

    fun changeAdminCredentials(currentPass: String, newUser: String, newPass: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.changeAdminCredentials(currentPass, newUser, newPass)
            if (res.success) {
                val updatedCfg = _uiState.value.connectionConfig.copy(
                    username = newUser.ifBlank { _uiState.value.connectionConfig.username },
                    password = newPass
                )
                app.prefs.saveConnectionConfig(updatedCfg)
                _uiState.update { it.copy(connectionConfig = updatedCfg) }
            }
            _uiState.update { it.copy(isLoading = false) }
            showBanner(res.message, !res.success)
        }
    }

    fun rebootRouter() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.reboot()
            _uiState.update { it.copy(isLoading = false) }
            showBanner(res.message, !res.success)
        }
    }

    fun reconnectDsl() {
        viewModelScope.launch {
            val res = app.activeDriver.reconnectDsl()
            showBanner(res.message, !res.success)
        }
    }

    fun fetchRawEndpoint(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val res = app.activeDriver.fetchRawEndpoint(path)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    rawConsoleOutput = "${res.message}\n\n${res.rawDetails}",
                    httpLogs = app.activeDriver.getHttpLogs()
                )
            }
        }
    }

    fun saveGeminiSettings(apiKey: String, model: String) {
        app.prefs.geminiApiKey = apiKey
        app.prefs.geminiModel = model
        _uiState.update { it.copy(geminiApiKey = apiKey.trim(), geminiModel = model.trim()) }
        showBanner("تم حفظ إعدادات Gemini بنجاح.")
    }

    fun sendAiMessage(text: String) {
        if (text.isBlank()) return
        val userMsg = ChatMessage(isUser = true, text = text.trim())
        _uiState.update { it.copy(chatMessages = it.chatMessages + userMsg, isAiThinking = true) }
        viewModelScope.launch {
            val reply = app.geminiAgent.chat(
                apiKey = _uiState.value.geminiApiKey,
                model = _uiState.value.geminiModel,
                userPrompt = text.trim()
            )
            val botMsg = ChatMessage(isUser = false, text = reply.text, toolCalls = reply.toolsCalled)
            _uiState.update {
                it.copy(chatMessages = it.chatMessages + botMsg, isAiThinking = false)
            }
            if (reply.toolsCalled.any { it.contains("optimize") || it.contains("update") || it.contains("set_") || it.contains("block") }) {
                refreshAll(silent = true)
            }
        }
    }

    fun startStopMcpServer(enable: Boolean) {
        val intent = Intent(app, McpForegroundService::class.java).apply {
            action = if (enable) McpForegroundService.ACTION_START else McpForegroundService.ACTION_STOP
        }
        try {
            if (enable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(intent)
                } else {
                    app.startService(intent)
                }
            } else {
                app.startService(intent)
            }
        } catch (_: Throwable) {
            if (enable) app.mcpServer.start() else app.mcpServer.stop()
            app.notifyMcpStateChanged()
        }
    }

    fun updateMcpPort(port: Int) {
        val safe = port.coerceIn(1024, 65535)
        app.prefs.mcpPort = safe
        app.notifyMcpStateChanged()
        showBanner("تم تحديث منفذ MCP إلى $safe (أعد تشغيل الخادم لتطبيقه).")
    }

    fun regenerateMcpToken() {
        app.prefs.regenerateMcpToken()
        app.notifyMcpStateChanged()
        showBanner("تم توليد Token أمان جديد لخادم MCP.")
    }

    fun buildAntigravityMcpJson(): String {
        val ip = LocalMcpServer.getLocalWifiIp()
        val port = _uiState.value.mcpState.port
        val token = _uiState.value.mcpState.authToken
        return """
{
  "mcpServers": {
    "netpulse-router": {
      "url": "http://$ip:$port/mcp",
      "headers": {
        "Authorization": "Bearer $token"
      }
    }
  }
}
        """.trimIndent()
    }
}
