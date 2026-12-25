package com.netpulse.router

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netpulse.router.ui.RouterViewModel
import com.netpulse.router.ui.screens.AiMcpScreen
import com.netpulse.router.ui.screens.DashboardScreen
import com.netpulse.router.ui.screens.DevicesNetworkScreen
import com.netpulse.router.ui.screens.SystemScreen
import com.netpulse.router.ui.screens.WifiControlScreen
import com.netpulse.router.ui.theme.NetPulseColors
import com.netpulse.router.ui.theme.NetPulseTheme

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* WiFi channel scan & foreground notification permissions handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)

        val app = application as NetPulseApp
        setContent {
            val vm: RouterViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = RouterViewModel(app) as T
                }
            )
            NetPulseAppRoot(vm)
        }
    }
}

private data class NavTab(
    val titleAr: String,
    val titleEn: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetPulseAppRoot(vm: RouterViewModel) {
    val state by vm.uiState.collectAsState()
    val ar = state.isArabic
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = remember {
        listOf(
            NavTab("الرئيسية", "Home", Icons.Rounded.Dashboard),
            NavTab("الواي فاي", "WiFi", Icons.Rounded.Wifi),
            NavTab("الأجهزة", "Devices", Icons.Rounded.Devices),
            NavTab("الذكاء", "AI/MCP", Icons.Rounded.AutoAwesome),
            NavTab("النظام", "System", Icons.Rounded.Settings)
        )
    }

    val layoutDir = if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr

    NetPulseTheme(darkTheme = state.isDarkTheme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Column {
                        CenterAlignedTopAppBar(
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            title = {
                                Text(
                                    text = if (ar) "NetPulse • تحكم الراوتر" else "NetPulse Router Control",
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        )
                        if (state.isLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = NetPulseColors.Teal
                            )
                        }
                    }
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(if (ar) tab.titleAr else tab.titleEn, maxLines = 1) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    AnimatedVisibility(visible = !state.bannerMessage.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (state.bannerIsError) NetPulseColors.Coral.copy(alpha = 0.16f) else NetPulseColors.Teal.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.bannerMessage ?: "",
                                    color = if (state.bannerIsError) NetPulseColors.Coral else NetPulseColors.Teal,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                IconButton(onClick = vm::clearBanner, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            0 -> DashboardScreen(
                                state = state,
                                onRefresh = { vm.refreshAll(false) },
                                onDiagnose = vm::runDiagnostics,
                                onAutoOptimize = vm::autoOptimizeSpeed,
                                onReboot = vm::rebootRouter,
                                onSwitchDemo = vm::switchToDemoMode,
                                onGoToSystem = { selectedTab = 4 },
                                onGoToWifi = { selectedTab = 1 }
                            )
                            1 -> WifiControlScreen(
                                state = state,
                                onSaveWifi = vm::saveWifi,
                                onAutoOptimize = vm::autoOptimizeSpeed
                            )
                            2 -> DevicesNetworkScreen(
                                state = state,
                                onToggleBlock = vm::toggleDeviceBlocked,
                                onSaveDns = vm::saveDns,
                                onSaveQos = vm::saveQos,
                                onRefresh = { vm.refreshAll(false) }
                            )
                            3 -> AiMcpScreen(
                                state = state,
                                mcpConfigJson = vm.buildAntigravityMcpJson(),
                                onSendAiMessage = vm::sendAiMessage,
                                onSaveGeminiSettings = vm::saveGeminiSettings,
                                onToggleMcpServer = vm::startStopMcpServer,
                                onUpdateMcpPort = vm::updateMcpPort,
                                onRegenerateToken = vm::regenerateMcpToken
                            )
                            4 -> SystemScreen(
                                state = state,
                                onConnect = vm::connectAndLogin,
                                onAutoDetect = vm::autoDetectRouter,
                                onChangeAdmin = vm::changeAdminCredentials,
                                onReboot = vm::rebootRouter,
                                onReconnectDsl = vm::reconnectDsl,
                                onFetchRaw = vm::fetchRawEndpoint,
                                onToggleLanguage = vm::toggleLanguage,
                                onToggleTheme = vm::toggleTheme
                            )
                        }
                    }
                }
            }
        }
    }
}
