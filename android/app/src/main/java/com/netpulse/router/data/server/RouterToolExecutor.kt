package com.netpulse.router.data.server

import com.netpulse.router.data.diagnostics.NetworkDiagnosticsEngine
import com.netpulse.router.data.drivers.RouterDriver
import com.netpulse.router.data.models.DnsConfig
import com.netpulse.router.data.models.QosConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Single source of truth for all router control tools exposed to:
 * 1) Local MCP Server (/mcp JSON-RPC 2.0) for Antigravity, Gemini CLI & Claude Desktop
 * 2) Built-in Gemini AI Assistant inside the Android app (native function calling)
 */
class RouterToolExecutor(
    private val driverProvider: () -> RouterDriver,
    private val gatewayProvider: () -> String,
    private val diagnostics: NetworkDiagnosticsEngine,
    private val onStateMutated: () -> Unit = {}
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    data class ToolDef(
        val name: String,
        val description: String,
        val parametersSchema: JsonObject
    )

    fun toolDefinitions(): List<ToolDef> = listOf(
        ToolDef(
            name = "router_get_status",
            description = "Get current router status, model (e.g. HG531 V1), WAN IP, uptime, firmware, and negotiated legacy TLS version/cipher.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_get_dsl_stats",
            description = "Read DSL line sync rate (kbps), max rate, SNR margin (dB), attenuation, CRC/FEC errors, and quality verdict.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_diagnose_speed",
            description = "Run full speed & health diagnostics: gateway ping, internet ping, jitter, DNS latency benchmarks, WiFi channel congestion, and actionable issues/recommendations.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_get_wifi_config",
            description = "Get current WiFi settings (SSID, channel, bandwidth, standard, encryption, TX power, WPS, hidden, max clients).",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_update_wifi",
            description = "Update WiFi settings on the router (SSID, password, channel, bandwidth, hide SSID, power, AES encryption, WPS, Short GI).",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("ssid") { put("type", "string"); put("description", "New WiFi network name") }
                    putJsonObject("password") { put("type", "string"); put("description", "New WiFi password (8+ chars)") }
                    putJsonObject("channel") { put("type", "integer"); put("description", "WiFi channel 1..13") }
                    putJsonObject("auto_channel") { put("type", "boolean") }
                    putJsonObject("bandwidth") { put("type", "string"); put("description", "20, 40, or 20/40") }
                    putJsonObject("hidden") { put("type", "boolean") }
                    putJsonObject("tx_power_percent") { put("type", "integer"); put("description", "20..100") }
                    putJsonObject("max_clients") { put("type", "integer"); put("description", "1..32") }
                    putJsonObject("wps_enabled") { put("type", "boolean") }
                    putJsonObject("short_gi") { put("type", "boolean") }
                    putJsonObject("aes_only") { put("type", "boolean") }
                }
            }
        ),
        ToolDef(
            name = "router_auto_optimize",
            description = "Automatically speed up and tune the router: picks best WiFi channel, switches to WPA2-AES, enables WMM + Short GI + 100% power, disables WPS, sets fastest DNS, enables QoS.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_list_devices",
            description = "List all devices currently connected to the router via WiFi or LAN with IP, MAC, signal dBm, and block status.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_block_device",
            description = "Block or unblock a device by its MAC address using the router's MAC filter.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("mac_address") { put("type", "string"); put("description", "Device MAC e.g. AA:BB:CC:DD:EE:FF") }
                    putJsonObject("blocked") { put("type", "boolean"); put("description", "true to block, false to unblock") }
                }
                putJsonArray("required") { add(JsonPrimitive("mac_address")); add(JsonPrimitive("blocked")) }
            }
        ),
        ToolDef(
            name = "router_set_dns",
            description = "Set primary and secondary DNS servers on the router's DHCP server (e.g., 1.1.1.1 / 1.0.0.1 for Cloudflare, 8.8.8.8 / 8.8.4.4 for Google).",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("primary_dns") { put("type", "string") }
                    putJsonObject("secondary_dns") { put("type", "string") }
                }
                putJsonArray("required") { add(JsonPrimitive("primary_dns")) }
            }
        ),
        ToolDef(
            name = "router_set_qos",
            description = "Configure QoS bandwidth priority preset: balanced, gaming, streaming, or download.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("enabled") { put("type", "boolean") }
                    putJsonObject("preset") { put("type", "string"); put("description", "balanced | gaming | streaming | download") }
                }
                putJsonArray("required") { add(JsonPrimitive("preset")) }
            }
        ),
        ToolDef(
            name = "router_reboot",
            description = "Reboot the router. Ask user before calling unless explicitly requested.",
            parametersSchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
        ),
        ToolDef(
            name = "router_change_admin_password",
            description = "Change the router's admin login username and/or password.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("current_password") { put("type", "string") }
                    putJsonObject("new_username") { put("type", "string") }
                    putJsonObject("new_password") { put("type", "string") }
                }
                putJsonArray("required") { add(JsonPrimitive("current_password")); add(JsonPrimitive("new_password")) }
            }
        )
    )

    fun mcpToolsJsonArray(): JsonArray = buildJsonArray {
        for (t in toolDefinitions()) {
            add(buildJsonObject {
                put("name", t.name)
                put("description", t.description)
                put("inputSchema", t.parametersSchema)
            })
        }
    }

    suspend fun execute(name: String, args: JsonObject): String {
        val driver = driverProvider()
        return try {
            when (name) {
                "router_get_status" -> json.encodeToString(driver.getSystemStatus())
                "router_get_dsl_stats" -> json.encodeToString(driver.getDslStats())
                "router_diagnose_speed" -> json.encodeToString(diagnostics.runFullDiagnostics(driver, gatewayProvider()))
                "router_get_wifi_config" -> json.encodeToString(driver.getWifiConfig())
                "router_update_wifi" -> {
                    val cur = driver.getWifiConfig()
                    val updated = cur.copy(
                        ssid = args["ssid"]?.jsonPrimitive?.content ?: cur.ssid,
                        password = args["password"]?.jsonPrimitive?.content ?: cur.password,
                        channel = args["channel"]?.jsonPrimitive?.intOrNull ?: cur.channel,
                        autoChannel = args["auto_channel"]?.jsonPrimitive?.booleanOrNull ?: cur.autoChannel,
                        bandwidth = args["bandwidth"]?.jsonPrimitive?.content ?: cur.bandwidth,
                        hidden = args["hidden"]?.jsonPrimitive?.booleanOrNull ?: cur.hidden,
                        txPowerPercent = args["tx_power_percent"]?.jsonPrimitive?.intOrNull ?: cur.txPowerPercent,
                        maxClients = args["max_clients"]?.jsonPrimitive?.intOrNull ?: cur.maxClients,
                        wpsEnabled = args["wps_enabled"]?.jsonPrimitive?.booleanOrNull ?: cur.wpsEnabled,
                        shortGuardInterval = args["short_gi"]?.jsonPrimitive?.booleanOrNull ?: cur.shortGuardInterval,
                        encryption = if (args["aes_only"]?.jsonPrimitive?.booleanOrNull == true) "AESEncryption" else cur.encryption
                    )
                    val res = driver.updateWifiConfig(updated)
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_auto_optimize" -> {
                    val res = diagnostics.autoOptimize(driver, gatewayProvider())
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_list_devices" -> json.encodeToString(driver.getConnectedDevices())
                "router_block_device" -> {
                    val mac = args["mac_address"]?.jsonPrimitive?.content ?: ""
                    val blocked = args["blocked"]?.jsonPrimitive?.booleanOrNull ?: true
                    val res = driver.setDeviceBlocked(mac, blocked)
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_set_dns" -> {
                    val cur = driver.getDnsConfig()
                    val p = args["primary_dns"]?.jsonPrimitive?.content ?: "1.1.1.1"
                    val s = args["secondary_dns"]?.jsonPrimitive?.content ?: if (p == "1.1.1.1") "1.0.0.1" else "8.8.4.4"
                    val res = driver.updateDnsConfig(cur.copy(primaryDns = p, secondaryDns = s))
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_set_qos" -> {
                    val preset = args["preset"]?.jsonPrimitive?.content ?: "balanced"
                    val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
                    val res = driver.updateQosConfig(QosConfig(enabled = enabled, preset = preset))
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_reboot" -> {
                    val res = driver.reboot()
                    onStateMutated()
                    json.encodeToString(res)
                }
                "router_change_admin_password" -> {
                    val cur = args["current_password"]?.jsonPrimitive?.content ?: ""
                    val newUser = args["new_username"]?.jsonPrimitive?.content ?: "admin"
                    val newPass = args["new_password"]?.jsonPrimitive?.content ?: ""
                    val res = driver.changeAdminCredentials(cur, newUser, newPass)
                    onStateMutated()
                    json.encodeToString(res)
                }
                else -> """{"error": "Unknown tool: $name"}"""
            }
        } catch (e: Throwable) {
            """{"error": "${e.message?.replace("\"", "'") ?: "Execution failed"}"}"""
        }
    }
}
