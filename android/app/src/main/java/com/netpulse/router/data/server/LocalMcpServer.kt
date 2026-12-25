package com.netpulse.router.data.server

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight embedded HTTP/1.1 + MCP (Model Context Protocol JSON-RPC 2.0) server
 * running directly inside the Android app so Antigravity, Gemini CLI, or any MCP client
 * can inspect, diagnose, and optimize the router in real time.
 */
class LocalMcpServer(
    private val toolExecutor: RouterToolExecutor,
    private val portProvider: () -> Int,
    private val tokenProvider: () -> String,
    private val onLog: (String) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private val requestCounter = AtomicInteger(0)
    private val logs = CopyOnWriteArrayList<String>()
    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    val isRunning: Boolean get() = running.get()
    val totalRequests: Int get() = requestCounter.get()
    @Volatile var lastClient: String = "—"
        private set

    fun getLogs(): List<String> = logs.toList().takeLast(30).reversed()

    private fun pushLog(entry: String) {
        logs.add(entry)
        if (logs.size > 80) logs.removeAt(0)
        onLog(entry)
    }

    fun start(): Boolean {
        if (running.get()) return true
        val port = portProvider()
        return try {
            val socket = ServerSocket(port)
            socket.reuseAddress = true
            serverSocket = socket
            running.set(true)
            pushLog("MCP Server started on port $port")

            scope.launch {
                while (running.get()) {
                    try {
                        val client = socket.accept()
                        scope.launch { handleClient(client) }
                    } catch (_: Throwable) {
                        if (!running.get()) break
                    }
                }
            }
            true
        } catch (e: Throwable) {
            pushLog("Failed to start server: ${e.message}")
            false
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Throwable) { }
        serverSocket = null
        pushLog("MCP Server stopped")
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 15000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())
            val clientIp = s.inetAddress?.hostAddress ?: "unknown"

            val rawHeaders = readHeaders(input) ?: return
            val lines = rawHeaders.split("\r\n")
            val requestLine = lines.firstOrNull()?.split(" ") ?: return
            if (requestLine.size < 2) return
            val method = requestLine[0].uppercase()
            val path = requestLine[1].substringBefore("?")

            val headers = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val bodyBytes = if (contentLength in 1..1_048_576) {
                ByteArray(contentLength).also { buf ->
                    var read = 0
                    while (read < contentLength) {
                        val r = input.read(buf, read, contentLength - read)
                        if (r <= 0) break
                        read += r
                    }
                }
            } else ByteArray(0)
            val body = String(bodyBytes, Charsets.UTF_8)

            if (method == "OPTIONS") {
                sendResponse(output, 204, "text/plain", "")
                return
            }

            requestCounter.incrementAndGet()
            lastClient = clientIp

            // Public health endpoint
            if (path == "/health") {
                val resp = buildJsonObject {
                    put("status", "ok")
                    put("service", "NetPulseRouter MCP Bridge")
                    put("requests", requestCounter.get())
                }.toString()
                sendResponse(output, 200, "application/json", resp)
                return
            }

            // Bearer token protection for all control endpoints
            val requiredToken = tokenProvider()
            val authHeader = headers["authorization"] ?: ""
            val queryToken = requestLine[1].substringAfter("token=", "").substringBefore("&")
            val authorized = requiredToken.isBlank() ||
                authHeader == "Bearer $requiredToken" ||
                queryToken == requiredToken

            if (!authorized) {
                pushLog("401 Unauthorized $method $path from $clientIp")
                sendResponse(output, 401, "application/json", """{"error":"Unauthorized. Provide Authorization: Bearer <token>"}""")
                return
            }

            pushLog("$method $path ← $clientIp")

            when {
                path == "/mcp" && method == "POST" -> {
                    val reply = handleMcpJsonRpc(body)
                    sendResponse(output, 200, "application/json", reply)
                }
                path == "/openapi.json" -> {
                    sendResponse(output, 200, "application/json", buildOpenApiSchema())
                }
                path == "/api/v1/tools" -> {
                    sendResponse(output, 200, "application/json", toolExecutor.mcpToolsJsonArray().toString())
                }
                path == "/api/v1/status" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_get_status", JsonObject(emptyMap())))
                path == "/api/v1/dsl" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_get_dsl_stats", JsonObject(emptyMap())))
                path == "/api/v1/wifi" && method == "GET" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_get_wifi_config", JsonObject(emptyMap())))
                path == "/api/v1/wifi" && method == "POST" -> {
                    val args = runCatching { json.parseToJsonElement(body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                    sendResponse(output, 200, "application/json", toolExecutor.execute("router_update_wifi", args))
                }
                path == "/api/v1/devices" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_list_devices", JsonObject(emptyMap())))
                path == "/api/v1/diagnose" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_diagnose_speed", JsonObject(emptyMap())))
                path == "/api/v1/optimize" && method == "POST" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_auto_optimize", JsonObject(emptyMap())))
                path == "/api/v1/dns" && method == "POST" -> {
                    val args = runCatching { json.parseToJsonElement(body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                    sendResponse(output, 200, "application/json", toolExecutor.execute("router_set_dns", args))
                }
                path == "/api/v1/qos" && method == "POST" -> {
                    val args = runCatching { json.parseToJsonElement(body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                    sendResponse(output, 200, "application/json", toolExecutor.execute("router_set_qos", args))
                }
                path == "/api/v1/reboot" && method == "POST" -> sendResponse(output, 200, "application/json", toolExecutor.execute("router_reboot", JsonObject(emptyMap())))
                else -> sendResponse(output, 404, "application/json", """{"error":"Not found","endpoints":["/health","/mcp","/api/v1/status","/api/v1/dsl","/api/v1/wifi","/api/v1/devices","/api/v1/diagnose","/api/v1/optimize","/api/v1/dns","/api/v1/qos","/api/v1/reboot","/openapi.json"]}""")
            }
        }
    }

    private suspend fun handleMcpJsonRpc(body: String): String {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", JsonPrimitive(0))
                putJsonObject("error") { put("code", -32700); put("message", "Invalid JSON") }
            }.toString()

        val id = obj["id"]
        val method = obj["method"]?.jsonPrimitive?.content ?: ""
        val params = obj["params"]?.jsonObject ?: JsonObject(emptyMap())

        val result = when (method) {
            "initialize" -> buildJsonObject {
                put("protocolVersion", "2024-11-05")
                putJsonObject("capabilities") { putJsonObject("tools") { put("listChanged", false) } }
                putJsonObject("serverInfo") { put("name", "netpulse-router"); put("version", "1.0.0") }
            }
            "ping" -> buildJsonObject {}
            "notifications/initialized" -> return ""
            "tools/list" -> buildJsonObject { put("tools", toolExecutor.mcpToolsJsonArray()) }
            "tools/call" -> {
                val toolName = params["name"]?.jsonPrimitive?.content ?: ""
                val toolArgs = params["arguments"]?.jsonObject ?: JsonObject(emptyMap())
                val outputText = toolExecutor.execute(toolName, toolArgs)
                buildJsonObject {
                    put("content", buildJsonArray {
                        add(buildJsonObject { put("type", "text"); put("text", outputText) })
                    })
                    put("isError", outputText.contains("\"error\""))
                }
            }
            else -> return buildJsonObject {
                put("jsonrpc", "2.0")
                if (id != null) put("id", id)
                putJsonObject("error") { put("code", -32601); put("message", "Method not found: $method") }
            }.toString()
        }

        return buildJsonObject {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id)
            put("result", result)
        }.toString()
    }

    private fun buildOpenApiSchema(): String = buildJsonObject {
        put("openapi", "3.1.0")
        putJsonObject("info") {
            put("title", "NetPulse Router Control API")
            put("version", "1.0.0")
            put("description", "Control legacy (Huawei HG531 V1) and modern WiFi routers via REST & MCP.")
        }
        putJsonObject("paths") {
            listOf("/api/v1/status", "/api/v1/dsl", "/api/v1/wifi", "/api/v1/devices", "/api/v1/diagnose", "/api/v1/optimize", "/api/v1/dns", "/api/v1/qos", "/api/v1/reboot")
                .forEach { p ->
                    putJsonObject(p) { putJsonObject("get") { put("summary", p) } }
                }
        }
    }.toString()

    private fun readHeaders(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var prev = 0
        while (sb.length < 16384) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            sb.append(b.toChar())
            if (sb.length >= 4 && sb.endsWith("\r\n\r\n")) break
            prev = b
        }
        return sb.toString()
    }

    private fun sendResponse(output: BufferedOutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "OK"
        }
        val header = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Headers: Authorization, Content-Type\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Connection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    companion object {
        fun getLocalWifiIp(): String {
            return try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.hostAddress?.startsWith("192.168.") == true }
                    ?.hostAddress
                    ?: "127.0.0.1"
            } catch (_: Throwable) {
                "127.0.0.1"
            }
        }
    }
}
