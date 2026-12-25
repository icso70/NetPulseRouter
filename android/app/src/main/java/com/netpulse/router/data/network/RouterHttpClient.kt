package com.netpulse.router.data.network

import com.netpulse.router.data.models.HttpLogEntry
import com.netpulse.router.data.models.TlsProbeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

data class RouterHttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String>,
    val finalUrl: String,
    val engine: String,
    val durationMs: Long
) {
    val isSuccessful: Boolean get() = statusCode in 200..399
}

/**
 * Unified HTTP/HTTPS client tailored for both legacy ISP routers (HG531 V1, H108N)
 * and modern JSON/REST routers (HG630/DG8045, ZTE H168N/H188A, TP-Link).
 * Automatically falls back from Android Conscrypt TLS -> BouncyCastle JSSE TLS 1.0/1.1 -> HTTP.
 */
class RouterHttpClient(
    private val timeoutSeconds: Int = 12,
    private val forceLegacyTls: Boolean = true
) {
    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
    private val logs = CopyOnWriteArrayList<HttpLogEntry>()

    @Volatile
    var lastTlsProtocol: String = "—"
        private set

    @Volatile
    var lastCipherSuite: String = "—"
        private set

    @Volatile
    var lastCertSubject: String = ""
        private set

    @Volatile
    var lastUsedBcFallback: Boolean = false
        private set

    @Volatile
    var activeScheme: String = "http"
        private set

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val hostCookies = cookieStore.getOrPut(url.host) { Collections.synchronizedList(mutableListOf()) }
            synchronized(hostCookies) {
                for (cookie in cookies) {
                    hostCookies.removeAll { it.name == cookie.name }
                    hostCookies.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val hostCookies = cookieStore[url.host]?.toMutableList() ?: mutableListOf()
            // Old Huawei HG531 V1 requires Language=en cookie to avoid login errors.
            if (hostCookies.none { it.name == "Language" }) {
                hostCookies.add(
                    Cookie.Builder()
                        .name("Language")
                        .value("en")
                        .domain(url.host)
                        .path("/")
                        .build()
                )
            }
            return hostCookies
        }
    }

    private fun buildClient(useBc: Boolean): OkHttpClient {
        val trustManager = LegacyTlsEngine.localRouterTrustManager()
        val sslFactory = LegacyTlsEngine.buildSslSocketFactory(useBc, trustManager) { proto, cipher, subject, bc ->
            lastTlsProtocol = proto
            lastCipherSuite = cipher
            lastCertSubject = subject
            lastUsedBcFallback = bc
        }

        return OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .sslSocketFactory(sslFactory, trustManager)
            .hostnameVerifier(LegacyTlsEngine.localHostnameVerifier())
            .protocols(listOf(Protocol.HTTP_1_1)) // Old routers choke on HTTP/2
            .connectTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val standardClient: OkHttpClient by lazy { buildClient(useBc = false) }
    private val bcLegacyClient: OkHttpClient by lazy { buildClient(useBc = true) }

    fun getLogs(): List<HttpLogEntry> = logs.toList().takeLast(60).reversed()

    fun clearCookies() {
        cookieStore.clear()
    }

    fun setCookie(host: String, name: String, value: String) {
        val list = cookieStore.getOrPut(host) { Collections.synchronizedList(mutableListOf()) }
        synchronized(list) {
            list.removeAll { it.name == name }
            list.add(
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(host)
                    .path("/")
                    .build()
            )
        }
    }

    fun getCookie(host: String, name: String): String? =
        cookieStore[host]?.firstOrNull { it.name == name }?.value

    private fun recordLog(method: String, url: String, code: Int, ms: Long, engine: String, note: String = "") {
        logs.add(HttpLogEntry(method = method, url = url, statusCode = code, durationMs = ms, engine = engine, note = note))
        if (logs.size > 120) {
            logs.removeAt(0)
        }
    }

    suspend fun probe(host: String, port: Int? = null, preferHttps: Boolean = true): TlsProbeInfo =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim().removePrefix("http://").removePrefix("https://").substringBefore("/")
            if (!LegacyTlsEngine.isPrivateLanHost(cleanHost)) {
                return@withContext TlsProbeInfo(
                    reachable = false,
                    notes = "العنوان ليس شبكة محلية (LAN) — ميزة TLS القديم مخصصة فقط لراوترات 192.168.x.x / 10.x.x.x."
                )
            }

            val schemes = if (preferHttps) listOf("https", "http") else listOf("http", "https")
            val errors = mutableListOf<String>()

            for (scheme in schemes) {
                val portSuffix = if (port != null) ":$port" else ""
                val url = "$scheme://$cleanHost$portSuffix/"
                val engines = if (scheme == "https" && forceLegacyTls) listOf(true, false) else listOf(false)

                for (useBc in engines) {
                    val engineName = if (scheme == "http") "HTTP/1.1" else if (useBc) "BCJSSE-Legacy" else "Android-Conscrypt"
                    val start = System.currentTimeMillis()
                    try {
                        val req = Request.Builder()
                            .url(url)
                            .header("User-Agent", "Mozilla/5.0 (compatible; NetPulseRouter/1.0)")
                            .header("Accept", "*/*")
                            .header("Connection", "close")
                            .build()
                        val client = if (useBc) bcLegacyClient else standardClient
                        client.newCall(req).execute().use { resp ->
                            val elapsed = System.currentTimeMillis() - start
                            activeScheme = scheme
                            recordLog("PROBE", url, resp.code, elapsed, engineName)
                            return@withContext TlsProbeInfo(
                                reachable = true,
                                protocol = scheme.uppercase(),
                                tlsVersion = if (scheme == "https") lastTlsProtocol else "Plain HTTP",
                                cipherSuite = if (scheme == "https") lastCipherSuite else "None",
                                usedBouncyCastleFallback = useBc,
                                certificateSubject = lastCertSubject,
                                httpStatus = resp.code,
                                serverHeader = resp.header("Server") ?: "",
                                latencyMs = elapsed,
                                notes = if (scheme == "https" && useBc) {
                                    "تم الاتصال بنجاح عبر محرك BouncyCastle TLS المتوافق مع الراوترات القديمة!"
                                } else {
                                    "تم الاتصال بالراوتر بنجاح."
                                }
                            )
                        }
                    } catch (e: Throwable) {
                        val elapsed = System.currentTimeMillis() - start
                        errors.add("$engineName -> ${e.javaClass.simpleName}: ${e.message}")
                        recordLog("PROBE", url, 0, elapsed, engineName, e.message ?: e.javaClass.simpleName)
                    }
                }
            }

            TlsProbeInfo(
                reachable = false,
                notes = "تعذر الوصول للراوتر على $cleanHost.\n" + errors.joinToString("\n")
            )
        }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null
    ): RouterHttpResponse = executeWithFallback("GET", url, headers, referer, body = null)

    suspend fun postForm(
        url: String,
        formParams: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null
    ): RouterHttpResponse {
        val formBody = FormBody.Builder().apply {
            formParams.forEach { (k, v) -> add(k, v) }
        }.build()
        return executeWithFallback("POST", url, headers, referer, body = formBody)
    }

    suspend fun postRaw(
        url: String,
        rawBody: String,
        contentType: String = "application/x-www-form-urlencoded; charset=UTF-8",
        headers: Map<String, String> = emptyMap(),
        referer: String? = null
    ): RouterHttpResponse {
        val reqBody = rawBody.toRequestBody(contentType.toMediaType())
        return executeWithFallback("POST", url, headers, referer, body = reqBody)
    }

    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null
    ): RouterHttpResponse = postRaw(url, jsonBody, "application/json; charset=UTF-8", headers, referer)

    private suspend fun executeWithFallback(
        method: String,
        url: String,
        headers: Map<String, String>,
        referer: String?,
        body: okhttp3.RequestBody?
    ): RouterHttpResponse = withContext(Dispatchers.IO) {
        val isHttps = url.startsWith("https://", ignoreCase = true)
        val tryOrder = if (isHttps && forceLegacyTls) listOf(true, false) else listOf(false)
        var lastError: Throwable? = null

        for (useBc in tryOrder) {
            val engineName = if (!isHttps) "HTTP/1.1" else if (useBc) "BCJSSE-Legacy" else "Android-TLS"
            val start = System.currentTimeMillis()
            try {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) NetPulseRouter/1.0")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Connection", "close")
                if (!referer.isNullOrBlank()) {
                    builder.header("Referer", referer)
                }
                headers.forEach { (k, v) -> builder.header(k, v) }
                if (method == "POST" && body != null) {
                    builder.post(body)
                } else {
                    builder.get()
                }
                val client = if (useBc) bcLegacyClient else standardClient
                client.newCall(builder.build()).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    val elapsed = System.currentTimeMillis() - start
                    val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString("; ") }
                    recordLog(method, url, resp.code, elapsed, engineName)
                    return@withContext RouterHttpResponse(
                        statusCode = resp.code,
                        body = text,
                        headers = respHeaders,
                        finalUrl = resp.request.url.toString(),
                        engine = engineName,
                        durationMs = elapsed
                    )
                }
            } catch (e: SSLHandshakeException) {
                lastError = e
                recordLog(method, url, 0, System.currentTimeMillis() - start, engineName, "TLS handshake failed: ${e.message}")
            } catch (e: IOException) {
                lastError = e
                recordLog(method, url, 0, System.currentTimeMillis() - start, engineName, e.message ?: "IO error")
            }
        }
        throw lastError ?: IOException("فشل الاتصال بـ $url")
    }

    companion object {
        fun extractCsrfToken(html: String): String? {
            val patterns = listOf(
                Regex("""csrf_token["']?\s*[:=]\s*["']([A-Za-z0-9_\-+/=]{8,128})["']"""),
                Regex("""name=["']csrf_token["'][^>]*value=["']([^"']+)["']"""),
                Regex("""value=["']([^"']+)["'][^>]*name=["']csrf_token["']"""),
                Regex("""meta[^>]*name=["']csrf_token["'][^>]*content=["']([^"']+)["']"""),
                Regex("""g_token\s*=\s*["']([^"']+)["']"""),
                Regex("""_sessionTOKEN\s*=\s*["']([^"']+)["']"""),
                Regex("""var\s+token\s*=\s*["']([^"']+)["']""")
            )
            for (regex in patterns) {
                val m = regex.find(html)
                if (m != null && m.groupValues[1].isNotBlank()) return m.groupValues[1]
            }
            return null
        }

        fun extractChallenge(html: String): String? {
            val patterns = listOf(
                Regex("""challange["']?\s*[:=]\s*["']([^"']{4,64})["']""", RegexOption.IGNORE_CASE),
                Regex("""challenge["']?\s*[:=]\s*["']([^"']{4,64})["']""", RegexOption.IGNORE_CASE),
                Regex("""var\s+g_?challange\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""id=["']challange["'][^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""name=["']challange["'][^>]*value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            )
            for (regex in patterns) {
                val m = regex.find(html)
                if (m != null && m.groupValues[1].isNotBlank()) return m.groupValues[1]
            }
            return null
        }
    }
}
