package com.netpulse.router

import android.app.Application
import com.netpulse.router.data.ai.GeminiRouterAgent
import com.netpulse.router.data.diagnostics.NetworkDiagnosticsEngine
import com.netpulse.router.data.drivers.RouterDriver
import com.netpulse.router.data.drivers.RouterFactory
import com.netpulse.router.data.models.McpServerState
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.server.LocalMcpServer
import com.netpulse.router.data.server.RouterToolExecutor
import com.netpulse.router.data.storage.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NetPulseApp : Application() {

    lateinit var prefs: AppPreferences
        private set

    lateinit var diagnostics: NetworkDiagnosticsEngine
        private set

    @Volatile
    var connectionConfig: RouterConnectionConfig = RouterConnectionConfig()

    @Volatile
    var activeDriver: RouterDriver = RouterFactory.create(com.netpulse.router.data.models.RouterProfileType.HUAWEI_HG531_V1)

    lateinit var toolExecutor: RouterToolExecutor
        private set

    lateinit var mcpServer: LocalMcpServer
        private set

    lateinit var geminiAgent: GeminiRouterAgent
        private set

    private val _mcpState = MutableStateFlow(McpServerState())
    val mcpState: StateFlow<McpServerState> = _mcpState.asStateFlow()

    private val _mutationCounter = MutableStateFlow(0)
    val mutationCounter: StateFlow<Int> = _mutationCounter.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(this)
        connectionConfig = prefs.loadConnectionConfig()
        activeDriver = RouterFactory.create(connectionConfig.profile)
        diagnostics = NetworkDiagnosticsEngine(this)

        toolExecutor = RouterToolExecutor(
            driverProvider = { activeDriver },
            gatewayProvider = { connectionConfig.host },
            diagnostics = diagnostics,
            onStateMutated = { _mutationCounter.value += 1 }
        )

        mcpServer = LocalMcpServer(
            toolExecutor = toolExecutor,
            portProvider = { prefs.mcpPort },
            tokenProvider = { prefs.mcpAuthToken },
            onLog = { notifyMcpStateChanged() }
        )

        geminiAgent = GeminiRouterAgent(toolExecutor)
        notifyMcpStateChanged()
    }

    fun switchDriver(cfg: RouterConnectionConfig) {
        connectionConfig = cfg
        prefs.saveConnectionConfig(cfg)
        activeDriver = RouterFactory.create(cfg.profile)
    }

    fun notifyMcpStateChanged() {
        _mcpState.value = McpServerState(
            running = mcpServer.isRunning,
            hostIp = LocalMcpServer.getLocalWifiIp(),
            port = prefs.mcpPort,
            authToken = prefs.mcpAuthToken,
            requestCount = mcpServer.totalRequests,
            lastClient = mcpServer.lastClient,
            recentLogs = mcpServer.getLogs()
        )
    }
}
