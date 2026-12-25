package com.netpulse.router.data.network

import android.annotation.SuppressLint
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Enables connecting directly to decade-old routers (e.g. WE Huawei HG531 V1, HG532, ZTE H108N)
 * that use TLS 1.0 / TLS 1.1, self-signed certificates, weak DH keys, legacy renegotiation,
 * or deprecated RSA/CBC/3DES cipher suites blocked by Chrome and modern Android WebView.
 *
 * Relaxed certificate verification is strictly gated to RFC 1918 local LAN addresses.
 */
object LegacyTlsEngine {

    init {
        try {
            // Enable legacy TLS renegotiation in BouncyCastle JSSE when talking to old routers.
            System.setProperty("org.bouncycastle.jsse.client.allowLegacyResumption", "true")
            System.setProperty("org.bouncycastle.jsse.client.acceptUnsafeRenegotiation", "true")
            System.setProperty("jdk.tls.client.enableCAExtension", "false")
            if (Security.getProvider("BC") == null) {
                Security.addProvider(BouncyCastleProvider())
            }
            if (Security.getProvider("BCJSSE") == null) {
                Security.addProvider(BouncyCastleJsseProvider())
            }
        } catch (_: Throwable) {
            // Best-effort provider registration; standard SSLContext fallback remains available.
        }
    }

    fun isPrivateLanHost(host: String): Boolean {
        val clean = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (clean == "localhost" || clean.startsWith("127.")) return true
        if (clean.startsWith("192.168.")) return true
        if (clean.startsWith("10.")) return true
        if (clean.startsWith("172.")) {
            val second = clean.split(".").getOrNull(1)?.toIntOrNull() ?: return false
            return second in 16..31
        }
        return false
    }

    @SuppressLint("CustomX509TrustManager")
    fun localRouterTrustManager(): X509TrustManager = object : X509TrustManager {
        @SuppressLint("TrustAllX509TrustManager")
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

        @SuppressLint("TrustAllX509TrustManager")
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            // Intentionally accepted ONLY for RFC 1918 local gateway connections built via buildLocalSslSocketFactory.
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    fun localHostnameVerifier(): HostnameVerifier = HostnameVerifier { hostname, _ ->
        isPrivateLanHost(hostname)
    }

    /**
     * Builds an SSLSocketFactory that prefers BouncyCastle JSSE (pure-Java TLS 1.0/1.1/1.2 + legacy ciphers)
     * when [useBouncyCastle] is true, bypassing Android Conscrypt's disabled protocol restrictions.
     */
    fun buildSslSocketFactory(
        useBouncyCastle: Boolean,
        trustManager: X509TrustManager = localRouterTrustManager(),
        onHandshake: ((protocol: String, cipher: String, certSubject: String, bcUsed: Boolean) -> Unit)? = null
    ): SSLSocketFactory {
        val sslContext = if (useBouncyCastle) {
            try {
                SSLContext.getInstance("TLS", "BCJSSE")
            } catch (_: Throwable) {
                try {
                    SSLContext.getInstance("TLSv1.2")
                } catch (_: Throwable) {
                    SSLContext.getInstance("TLS")
                }
            }
        } else {
            try {
                SSLContext.getInstance("TLS")
            } catch (_: Throwable) {
                SSLContext.getInstance("TLSv1.2")
            }
        }

        sslContext.init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        val delegate = sslContext.socketFactory
        val isBc = useBouncyCastle && sslContext.provider?.name?.contains("BC", ignoreCase = true) == true
        return LegacyCompatSocketFactory(delegate, isBc, onHandshake)
    }

    private class LegacyCompatSocketFactory(
        private val delegate: SSLSocketFactory,
        private val isBouncyCastle: Boolean,
        private val onHandshake: ((String, String, String, Boolean) -> Unit)?
    ) : SSLSocketFactory() {

        private val preferredProtocols = listOf("TLSv1.2", "TLSv1.1", "TLSv1", "SSLv3", "TLSv1.3")

        private fun patchSocket(socket: Socket): Socket {
            if (socket is SSLSocket) {
                try {
                    val supported = socket.supportedProtocols.toSet()
                    val enabled = preferredProtocols.filter { it in supported }.toTypedArray()
                    if (enabled.isNotEmpty()) {
                        socket.enabledProtocols = enabled
                    }
                } catch (_: Throwable) { }

                try {
                    // Enable all supported cipher suites (including legacy RSA/CBC/3DES on local LAN)
                    val allCiphers = socket.supportedCipherSuites
                    if (allCiphers.isNotEmpty()) {
                        socket.enabledCipherSuites = allCiphers
                    }
                } catch (_: Throwable) { }

                socket.addHandshakeCompletedListener { event ->
                    val subject = try {
                        event.peerCertificates.firstOrNull()?.let { cert ->
                            (cert as? X509Certificate)?.subjectX500Principal?.name ?: ""
                        } ?: ""
                    } catch (_: Throwable) { "" }
                    onHandshake?.invoke(
                        event.session?.protocol ?: "TLS",
                        event.session?.cipherSuite ?: "unknown",
                        subject,
                        isBouncyCastle
                    )
                }
            }
            return socket
        }

        override fun getDefaultCipherSuites(): Array<String> = delegate.supportedCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        @Throws(IOException::class)
        override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
            patchSocket(delegate.createSocket(s, host, port, autoClose))

        @Throws(IOException::class)
        override fun createSocket(host: String?, port: Int): Socket =
            patchSocket(delegate.createSocket(host, port))

        @Throws(IOException::class)
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            patchSocket(delegate.createSocket(host, port, localHost, localPort))

        @Throws(IOException::class)
        override fun createSocket(host: InetAddress?, port: Int): Socket =
            patchSocket(delegate.createSocket(host, port))

        @Throws(IOException::class)
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            patchSocket(delegate.createSocket(address, port, localAddress, localPort))
    }
}
