package com.netpulse.netpulse_router

import android.annotation.SuppressLint
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Native Android MethodChannel bridge implementing legacy TLS 1.0/1.1 + weak RSA/CBC/3DES
 * ciphers + unsafe legacy renegotiation via BouncyCastle JSSE, strictly for RFC 1918 LAN routers.
 */
class LegacyHttpBridge : MethodChannel.MethodCallHandler {
    private val executor = Executors.newCachedThreadPool()

    @Volatile private var lastProtocol = "TLSv1"
    @Volatile private var lastCipher = "legacy"

    init {
        try {
            System.setProperty("org.bouncycastle.jsse.client.allowLegacyResumption", "true")
            System.setProperty("org.bouncycastle.jsse.client.acceptUnsafeRenegotiation", "true")
            if (Security.getProvider("BC") == null) Security.addProvider(BouncyCastleProvider())
            if (Security.getProvider("BCJSSE") == null) Security.addProvider(BouncyCastleJsseProvider())
        } catch (_: Throwable) { }
    }

    private fun isPrivateLan(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h == "localhost" || h.startsWith("127.") || h.startsWith("192.168.") || h.startsWith("10.")) return true
        if (h.startsWith("172.")) {
            val second = h.split(".").getOrNull(1)?.toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    @SuppressLint("CustomX509TrustManager")
    private fun trustLocalOnly(): X509TrustManager = object : X509TrustManager {
        @SuppressLint("TrustAllX509TrustManager")
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        @SuppressLint("TrustAllX509TrustManager")
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun buildClient(timeoutMs: Long): OkHttpClient {
        val tm = trustLocalOnly()
        val ctx = try {
            SSLContext.getInstance("TLS", "BCJSSE")
        } catch (_: Throwable) {
            SSLContext.getInstance("TLS")
        }
        ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
        val sf = PatchSocketFactory(ctx.socketFactory) { p, c ->
            lastProtocol = p
            lastCipher = c
        }
        return OkHttpClient.Builder()
            .sslSocketFactory(sf, tm)
            .hostnameVerifier(HostnameVerifier { host, _ -> isPrivateLan(host) })
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        if (call.method != "request") {
            result.notImplemented()
            return
        }
        val method = call.argument<String>("method") ?: "GET"
        val url = call.argument<String>("url") ?: ""
        val body = call.argument<String>("body") ?: ""
        val timeoutMs = (call.argument<Int>("timeoutMs") ?: 12000).toLong()
        @Suppress("UNCHECKED_CAST")
        val headers = call.argument<Map<String, String>>("headers") ?: emptyMap()

        val host = try { URI(url).host ?: "" } catch (_: Throwable) { "" }
        if (!isPrivateLan(host)) {
            result.error("NOT_LAN", "Legacy TLS bridge is strictly restricted to private LAN hosts.", null)
            return
        }

        executor.execute {
            try {
                val client = buildClient(timeoutMs)
                val reqBuilder = Request.Builder().url(url)
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (method.equals("POST", ignoreCase = true)) {
                    val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                        ?: "application/x-www-form-urlencoded; charset=UTF-8"
                    reqBuilder.post(body.toRequestBody(ct.toMediaType()))
                } else {
                    reqBuilder.get()
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val respBody = resp.body?.string() ?: ""
                    val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
                    val map = mapOf(
                        "statusCode" to resp.code,
                        "body" to respBody,
                        "headers" to respHeaders,
                        "engine" to "Android-BCJSSE-Legacy",
                        "tlsVersion" to lastProtocol,
                        "cipherSuite" to lastCipher
                    )
                    android.os.Handler(android.os.Looper.getMainLooper()).post { result.success(map) }
                }
            } catch (e: Throwable) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    result.error("LEGACY_TLS_ERR", e.message ?: e.javaClass.simpleName, null)
                }
            }
        }
    }

    private class PatchSocketFactory(
        private val delegate: SSLSocketFactory,
        private val onHandshake: (String, String) -> Unit
    ) : SSLSocketFactory() {
        private val order = listOf("TLSv1.2", "TLSv1.1", "TLSv1", "SSLv3", "TLSv1.3")
        private fun patch(s: Socket): Socket {
            if (s is SSLSocket) {
                runCatching {
                    val supported = s.supportedProtocols.toSet()
                    val enabled = order.filter { it in supported }.toTypedArray()
                    if (enabled.isNotEmpty()) s.enabledProtocols = enabled
                }
                runCatching { s.enabledCipherSuites = s.supportedCipherSuites }
                s.addHandshakeCompletedListener { ev ->
                    onHandshake(ev.session?.protocol ?: "TLS", ev.session?.cipherSuite ?: "legacy")
                }
            }
            return s
        }
        override fun getDefaultCipherSuites(): Array<String> = delegate.supportedCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
        @Throws(IOException::class)
        override fun createSocket(s: Socket?, h: String?, p: Int, a: Boolean) = patch(delegate.createSocket(s, h, p, a))
        @Throws(IOException::class)
        override fun createSocket(h: String?, p: Int) = patch(delegate.createSocket(h, p))
        @Throws(IOException::class)
        override fun createSocket(h: String?, p: Int, lh: InetAddress?, lp: Int) = patch(delegate.createSocket(h, p, lh, lp))
        @Throws(IOException::class)
        override fun createSocket(h: InetAddress?, p: Int) = patch(delegate.createSocket(h, p))
        @Throws(IOException::class)
        override fun createSocket(a: InetAddress?, p: Int, la: InetAddress?, lp: Int) = patch(delegate.createSocket(a, p, la, lp))
    }
}
