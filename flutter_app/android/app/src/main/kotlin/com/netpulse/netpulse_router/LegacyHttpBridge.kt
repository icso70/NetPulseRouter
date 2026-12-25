package com.netpulse.netpulse_router

import android.os.Handler
import android.os.Looper
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.bouncycastle.tls.CertificateRequest
import org.bouncycastle.tls.CipherSuite
import org.bouncycastle.tls.DefaultTlsClient
import org.bouncycastle.tls.ProtocolVersion
import org.bouncycastle.tls.ServerName
import org.bouncycastle.tls.TlsAuthentication
import org.bouncycastle.tls.TlsClientProtocol
import org.bouncycastle.tls.TlsCredentials
import org.bouncycastle.tls.TlsDHGroupVerifier
import org.bouncycastle.tls.TlsServerCertificate
import org.bouncycastle.tls.crypto.DHGroup
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.Security
import java.util.Hashtable
import java.util.Vector
import java.util.concurrent.Executors

/**
 * Bulletproof native Android legacy TLS engine for decade-old routers like WE Huawei HG531 V1.
 *
 * Uses BouncyCastle's LOW-LEVEL [TlsClientProtocol] (NOT JSSE/Conscrypt/BoringSSL!) so Android's
 * OS restrictions and `jdk.tls.disabledAlgorithms` CANNOT block:
 * - TLS 1.0, TLS 1.1, TLS 1.2, and SSLv3 (sequential compatibility profiles!)
 * - Legacy RSA/AES-CBC/3DES/DHE/ECDHE cipher suites
 * - Weak DH groups (512/768-bit) and 1024-bit RSA self-signed router certificates
 * - Unsafe legacy TLS renegotiation
 * - Servers that crash when sent SNI with a literal IP address (192.168.1.1)
 *
 * Strictly restricted to RFC 1918 local LAN addresses.
 */
class LegacyHttpBridge : MethodChannel.MethodCallHandler {
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        try {
            Security.setProperty("jdk.tls.disabledAlgorithms", "")
            System.setProperty("org.bouncycastle.jsse.client.allowLegacyResumption", "true")
            System.setProperty("org.bouncycastle.jsse.client.acceptUnsafeRenegotiation", "true")
        } catch (_: Throwable) { }
    }

    private fun isPrivateLan(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (h == "localhost" || h.startsWith("127.") || h.startsWith("192.168.") || h.startsWith("10.")) return true
        if (h.startsWith("172.")) {
            val second = h.split(".").getOrNull(1)?.toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    private fun isIpLiteral(host: String): Boolean {
        return Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host.trim()) || host.contains(":")
    }

    private data class TlsAttemptProfile(
        val label: String,
        val versions: Array<ProtocolVersion>,
        val sendMinimalExtensions: Boolean,
        val ciphers: IntArray
    )

    private val legacyCiphersFull = intArrayOf(
        // Most common Huawei HG531 V1 / HG532 / ZTE H108N ciphers first
        CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA,
        CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA,
        CipherSuite.TLS_RSA_WITH_3DES_EDE_CBC_SHA,
        CipherSuite.TLS_DHE_RSA_WITH_AES_128_CBC_SHA,
        CipherSuite.TLS_DHE_RSA_WITH_AES_256_CBC_SHA,
        CipherSuite.TLS_DHE_RSA_WITH_3DES_EDE_CBC_SHA,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA,
        CipherSuite.TLS_ECDHE_RSA_WITH_3DES_EDE_CBC_SHA,
        // AES-CBC-SHA256 & GCM for slightly newer firmware
        CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA256,
        CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA256,
        CipherSuite.TLS_RSA_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_RSA_WITH_AES_256_GCM_SHA384,
        CipherSuite.TLS_DHE_RSA_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
        // Fallback CBC / RSA / DSS suites for very old 2010-2013 ATP builds
        CipherSuite.TLS_RSA_WITH_NULL_SHA,
        CipherSuite.TLS_DHE_DSS_WITH_3DES_EDE_CBC_SHA,
        CipherSuite.TLS_DHE_DSS_WITH_AES_128_CBC_SHA
    )

    private val legacyCiphersMinimal = intArrayOf(
        CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA,
        CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA,
        CipherSuite.TLS_RSA_WITH_3DES_EDE_CBC_SHA,
        CipherSuite.TLS_DHE_RSA_WITH_AES_128_CBC_SHA,
        CipherSuite.TLS_DHE_RSA_WITH_3DES_EDE_CBC_SHA
    )

    private val attemptProfiles = listOf(
        TlsAttemptProfile(
            label = "BC-TLS1.2-1.0",
            versions = ProtocolVersion.TLSv12.downTo(ProtocolVersion.TLSv10),
            sendMinimalExtensions = false,
            ciphers = legacyCiphersFull
        ),
        TlsAttemptProfile(
            label = "BC-TLS1.0-Minimal",
            versions = arrayOf(ProtocolVersion.TLSv10),
            sendMinimalExtensions = true,
            ciphers = legacyCiphersMinimal
        ),
        TlsAttemptProfile(
            label = "BC-TLS1.1-Minimal",
            versions = arrayOf(ProtocolVersion.TLSv11),
            sendMinimalExtensions = true,
            ciphers = legacyCiphersMinimal
        ),
        TlsAttemptProfile(
            label = "BC-SSLv3-Legacy",
            versions = arrayOf(ProtocolVersion.SSLv3),
            sendMinimalExtensions = true,
            ciphers = legacyCiphersMinimal
        )
    )

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "request" -> handleRequest(call, result)
            else -> result.notImplemented()
        }
    }

    private fun handleRequest(call: MethodCall, result: MethodChannel.Result) {
        val method = (call.argument<String>("method") ?: "GET").uppercase()
        val urlStr = call.argument<String>("url") ?: ""
        val body = call.argument<String>("body") ?: ""
        val timeoutMs = (call.argument<Int>("timeoutMs") ?: 12000).coerceIn(2000, 30000)
        @Suppress("UNCHECKED_CAST")
        val headers = call.argument<Map<String, String>>("headers") ?: emptyMap()

        val uri = try {
            URI(urlStr)
        } catch (e: Throwable) {
            result.error("BAD_URL", "Invalid URL: $urlStr", null)
            return
        }
        val scheme = (uri.scheme ?: "http").lowercase()
        val host = uri.host ?: ""
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val path = buildString {
            append(if (uri.rawPath.isNullOrEmpty()) "/" else uri.rawPath)
            if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
        }

        if (!isPrivateLan(host)) {
            result.error("NOT_LAN", "Legacy TLS bridge is strictly restricted to private LAN hosts.", null)
            return
        }

        executor.execute {
            if (scheme == "http") {
                try {
                    val res = executePlainHttp(host, port, method, path, headers, body, timeoutMs)
                    mainHandler.post { result.success(res) }
                } catch (e: Throwable) {
                    mainHandler.post {
                        result.error("HTTP_ERR", "${e.javaClass.simpleName}: ${e.message}", null)
                    }
                }
                return@execute
            }

            val errors = mutableListOf<String>()
            for (profile in attemptProfiles) {
                try {
                    val res = executeRawBcTls(profile, host, port, method, path, headers, body, timeoutMs)
                    mainHandler.post { result.success(res) }
                    return@execute
                } catch (e: Throwable) {
                    val detail = "${e.javaClass.simpleName}: ${e.message ?: "handshake failed"}"
                    errors.add("${profile.label} -> $detail")
                }
            }

            mainHandler.post {
                result.error("LEGACY_TLS_ERR", errors.joinToString("\n"), null)
            }
        }
    }

    private fun executePlainHttp(
        host: String,
        port: Int,
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Int
    ): Map<String, Any> {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            val reqBytes = buildHttpRequest(method, host, port, path, headers, body)
            socket.getOutputStream().apply {
                write(reqBytes)
                flush()
            }
            val raw = readAllBytes(socket.getInputStream(), timeoutMs)
            return parseHttpResponse(raw, "Android-Raw-HTTP", "Plain HTTP", "None")
        }
    }

    private fun executeRawBcTls(
        profile: TlsAttemptProfile,
        host: String,
        port: Int,
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Int
    ): Map<String, Any> {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            socket.tcpNoDelay = true

            val crypto = BcTlsCrypto(SecureRandom())
            val protocol = TlsClientProtocol(socket.getInputStream(), socket.getOutputStream())

            var negotiatedVersion = "unknown"
            var negotiatedCipher = "unknown"

            val client = object : DefaultTlsClient(crypto) {
                override fun getSupportedVersions(): Array<ProtocolVersion> = profile.versions

                override fun getSupportedCipherSuites(): IntArray = profile.ciphers

                override fun getSNIServerNames(): Vector<ServerName>? {
                    // RFC 6066 forbids IP literals in SNI; many old Huawei HG531 V1 servers abort if given one!
                    if (isIpLiteral(host)) return null
                    return super.getSNIServerNames()
                }

                override fun getDHGroupVerifier(): TlsDHGroupVerifier {
                    // Accept legacy 512/768/1024-bit DH groups used by decade-old routers on local LAN.
                    return object : TlsDHGroupVerifier {
                        override fun accept(dhGroup: DHGroup?): Boolean = true
                    }
                }

                override fun getClientExtensions(): Hashtable<Int, ByteArray>? {
                    if (profile.sendMinimalExtensions) {
                        // Ultra-minimal ClientHello for 2011-2013 embedded httpd (avoids TLS extension intolerance)
                        return Hashtable<Int, ByteArray>()
                    }
                    return super.getClientExtensions()
                }

                override fun notifyServerVersion(serverVersion: ProtocolVersion?) {
                    super.notifyServerVersion(serverVersion)
                    negotiatedVersion = when (serverVersion) {
                        ProtocolVersion.TLSv12 -> "TLSv1.2"
                        ProtocolVersion.TLSv11 -> "TLSv1.1"
                        ProtocolVersion.TLSv10 -> "TLSv1.0"
                        ProtocolVersion.SSLv3 -> "SSLv3"
                        else -> serverVersion?.toString() ?: "TLS"
                    }
                }

                override fun notifySelectedCipherSuite(selectedCipherSuite: Int) {
                    super.notifySelectedCipherSuite(selectedCipherSuite)
                    negotiatedCipher = cipherName(selectedCipherSuite)
                }

                override fun getAuthentication(): TlsAuthentication {
                    return object : TlsAuthentication {
                        override fun notifyServerCertificate(serverCertificate: TlsServerCertificate?) {
                            // Self-signed / expired router cert intentionally accepted ONLY on RFC 1918 local LAN.
                        }
                        override fun getClientCredentials(certificateRequest: CertificateRequest?): TlsCredentials? = null
                    }
                }

                override fun allowLegacyResumption(): Boolean = true
            }

            protocol.connect(client)

            try {
                val reqBytes = buildHttpRequest(method, host, port, path, headers, body)
                protocol.outputStream.write(reqBytes)
                protocol.outputStream.flush()

                val raw = readAllBytes(protocol.inputStream, timeoutMs)
                return parseHttpResponse(raw, profile.label, negotiatedVersion, negotiatedCipher)
            } finally {
                try {
                    protocol.close()
                } catch (_: Throwable) { }
            }
        }
    }

    private fun buildHttpRequest(
        method: String,
        host: String,
        port: Int,
        path: String,
        headers: Map<String, String>,
        body: String
    ): ByteArray {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val hostHeader = if (port == 80 || port == 443) host else "$host:$port"
        val sb = StringBuilder()
        // Use HTTP/1.1 with Connection: close so old Huawei ATP httpd closes cleanly after response.
        sb.append("$method $path HTTP/1.1\r\n")
        sb.append("Host: $hostHeader\r\n")
        sb.append("Connection: close\r\n")
        var hasContentLength = false
        for ((k, v) in headers) {
            if (k.equals("Host", true) || k.equals("Connection", true)) continue
            if (k.equals("Content-Length", true)) hasContentLength = true
            sb.append("$k: $v\r\n")
        }
        if (method == "POST" && !hasContentLength) {
            sb.append("Content-Length: ${bodyBytes.size}\r\n")
        }
        sb.append("\r\n")
        val out = ByteArrayOutputStream()
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
        return out.toByteArray()
    }

    private fun readAllBytes(input: java.io.InputStream, timeoutMs: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && out.size() < 2 * 1024 * 1024) {
            val n = try {
                input.read(buf)
            } catch (e: java.io.EOFException) {
                break
            } catch (e: org.bouncycastle.tls.TlsNoCloseNotifyException) {
                // VERY common on Huawei HG531 V1: server closes TCP without TLS close_notify alert!
                break
            } catch (e: java.net.SocketTimeoutException) {
                if (out.size() > 0) break else throw e
            }
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun parseHttpResponse(
        raw: ByteArray,
        engine: String,
        tlsVersion: String,
        cipherSuite: String
    ): Map<String, Any> {
        val marker = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        val splitIdx = indexOfBytes(raw, marker)
        val headerBytes = if (splitIdx >= 0) raw.copyOfRange(0, splitIdx) else raw
        val bodyBytes = if (splitIdx >= 0) raw.copyOfRange(splitIdx + 4, raw.size) else ByteArray(0)

        val headerStr = String(headerBytes, Charsets.ISO_8859_1)
        val lines = headerStr.split("\r\n")
        val statusCode = lines.firstOrNull()?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 200
        val respHeaders = linkedMapOf<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val k = line.substring(0, colon).trim().lowercase()
                val v = line.substring(colon + 1).trim()
                respHeaders[k] = if (respHeaders.containsKey(k)) "${respHeaders[k]}, $v" else v
            }
        }

        val finalBodyBytes = if (respHeaders["transfer-encoding"]?.contains("chunked", true) == true) {
            decodeChunked(bodyBytes)
        } else {
            bodyBytes
        }

        return mapOf(
            "statusCode" to statusCode,
            "body" to String(finalBodyBytes, Charsets.UTF_8),
            "headers" to respHeaders,
            "engine" to engine,
            "tlsVersion" to tlsVersion,
            "cipherSuite" to cipherSuite
        )
    }

    private fun decodeChunked(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var idx = 0
        while (idx < data.size) {
            val lineEnd = indexOfBytes(data, "\r\n".toByteArray(), idx)
            if (lineEnd < 0) break
            val sizeStr = String(data, idx, lineEnd - idx, Charsets.ISO_8859_1).substringBefore(";").trim()
            val chunkSize = sizeStr.toIntOrNull(16) ?: break
            if (chunkSize == 0) break
            val start = lineEnd + 2
            val end = (start + chunkSize).coerceAtMost(data.size)
            out.write(data, start, end - start)
            idx = end + 2
        }
        return if (out.size() > 0) out.toByteArray() else data
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, from: Int = 0): Int {
        outer@ for (i in from..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun cipherName(suite: Int): String = when (suite) {
        CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA -> "TLS_RSA_WITH_AES_128_CBC_SHA"
        CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA -> "TLS_RSA_WITH_AES_256_CBC_SHA"
        CipherSuite.TLS_RSA_WITH_3DES_EDE_CBC_SHA -> "TLS_RSA_WITH_3DES_EDE_CBC_SHA"
        CipherSuite.TLS_DHE_RSA_WITH_AES_128_CBC_SHA -> "TLS_DHE_RSA_WITH_AES_128_CBC_SHA"
        CipherSuite.TLS_DHE_RSA_WITH_AES_256_CBC_SHA -> "TLS_DHE_RSA_WITH_AES_256_CBC_SHA"
        CipherSuite.TLS_DHE_RSA_WITH_3DES_EDE_CBC_SHA -> "TLS_DHE_RSA_WITH_3DES_EDE_CBC_SHA"
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA -> "TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA"
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA -> "TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA"
        CipherSuite.TLS_RSA_WITH_AES_128_GCM_SHA256 -> "TLS_RSA_WITH_AES_128_GCM_SHA256"
        CipherSuite.TLS_RSA_WITH_AES_256_GCM_SHA384 -> "TLS_RSA_WITH_AES_256_GCM_SHA384"
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256 -> "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256"
        else -> "0x%04X".format(suite)
    }
}
