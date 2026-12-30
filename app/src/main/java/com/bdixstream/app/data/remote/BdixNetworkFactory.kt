package com.bdixstream.app.data.remote

import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * URL sanitizer and OkHttp factory tailored to real-world Bangladesh BDIX FTP/HTTP servers:
 * - Safely percent-encodes spaces, brackets, and Unicode without double-encoding %XX sequences.
 * - Forces HTTP/1.1 on streaming sockets to avoid HTTP/2 resets on legacy BDIX Nginx/Apache servers.
 * - Injects same-origin Referer & Browser User-Agent to satisfy BDIX anti-hotlink checks.
 * - Accepts self-signed / IP-mismatched certificates commonly deployed on BDIX HTTPS servers.
 */
object BdixNetworkFactory {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val PERCENT_ENCODED_REGEX = Regex("""%[0-9A-Fa-f]{2}""")

    /**
     * Normalizes raw BDIX HTTP/HTTPS/FTP URLs so ExoPlayer & OkHttp never fail on
     * spaces, square brackets ([1080p]), curly braces, or unescaped Unicode in filenames.
     */
    fun normalizeMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("demo://", ignoreCase = true)) return trimmed

        val schemeSep = trimmed.indexOf("://")
        if (schemeSep <= 0) return trimmed

        val scheme = trimmed.substring(0, schemeSep)
        val afterScheme = trimmed.substring(schemeSep + 3)
        val pathStart = afterScheme.indexOf('/')
        if (pathStart < 0) return trimmed

        val authority = afterScheme.substring(0, pathStart)
        val rest = afterScheme.substring(pathStart)
        val queryIdx = rest.indexOf('?')
        val rawPath = if (queryIdx >= 0) rest.substring(0, queryIdx) else rest
        val query = if (queryIdx >= 0) rest.substring(queryIdx) else ""

        val encodedPath = encodePathPreservingPercent(rawPath)
        return "$scheme://$authority$encodedPath$query"
    }

    private fun encodePathPreservingPercent(path: String): String {
        val sb = StringBuilder(path.length + 16)
        var i = 0
        while (i < path.length) {
            val c = path[i]
            if (c == '%' && i + 2 < path.length && PERCENT_ENCODED_REGEX.matches(path.substring(i, i + 3))) {
                sb.append(path, i, i + 3)
                i += 3
                continue
            }
            if (isSafePathChar(c)) {
                sb.append(c)
            } else {
                val bytes = c.toString().toByteArray(Charsets.UTF_8)
                for (b in bytes) {
                    sb.append('%')
                    sb.append(HEX_CHARS[(b.toInt() shr 4) and 0xF])
                    sb.append(HEX_CHARS[b.toInt() and 0xF])
                }
            }
            i++
        }
        return sb.toString()
    }

    private fun isSafePathChar(c: Char): Boolean {
        return (c in 'A'..'Z') ||
            (c in 'a'..'z') ||
            (c in '0'..'9') ||
            c == '/' || c == '-' || c == '_' || c == '.' || c == '~' ||
            c == '!' || c == '$' || c == '&' || c == '\'' || c == '(' || c == ')' ||
            c == '*' || c == '+' || c == ',' || c == ';' || c == '=' || c == ':' || c == '@'
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    /**
     * Lightweight, low-RAM OkHttpClient for BDIX API/directory probing and crawling.
     */
    fun createApiClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(6, 30, TimeUnit.SECONDS))
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(bdixHeaderInterceptor(isStreaming = false))
        applyLenientSsl(builder)
        return builder.build()
    }

    /**
     * Dedicated OkHttpClient for ExoPlayer media streaming from BDIX servers:
     * - HTTP/1.1 + Accept-Encoding: identity for clean Content-Length and byte-range seeking
     * - Clean browser User-Agent (no forced Referer on CircleFTP file nodes; same-origin Referer on DhakaFlix/FTPBD)
     * - Lenient TLS for self-signed BDIX IPs and bounded connection pool for low RAM
     */
    fun createStreamingClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(bdixHeaderInterceptor(isStreaming = true))
        applyLenientSsl(builder)
        return builder.build()
    }

    private fun bdixHeaderInterceptor(isStreaming: Boolean): Interceptor = Interceptor { chain ->
        val original = chain.request()
        val reqBuilder = original.newBuilder()
        if (original.header("User-Agent") == null) {
            reqBuilder.header("User-Agent", USER_AGENT)
        }
        if (original.header("Accept") == null) {
            reqBuilder.header("Accept", "*/*")
        }
        if (isStreaming) {
            if (original.header("Accept-Encoding") == null) {
                reqBuilder.header("Accept-Encoding", "identity")
            }
            val url = original.url
            val isLocalhost = url.host == "127.0.0.1" || url.host == "localhost"
            val isCircleFtp = CircleFtpApi.isCircleFtpHost(url.host)
            if (!isLocalhost && !isCircleFtp && original.header("Referer") == null) {
                val defaultPort = (url.scheme == "http" && url.port == 80) ||
                    (url.scheme == "https" && url.port == 443)
                val portPart = if (defaultPort) "" else ":${url.port}"
                reqBuilder.header("Referer", "${url.scheme}://${url.host}$portPart/")
            }
        }
        chain.proceed(reqBuilder.build())
    }

    private fun applyLenientSsl(builder: OkHttpClient.Builder) {
        runCatching {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
            }
            builder.sslSocketFactory(sslContext.socketFactory, trustAll)
            builder.hostnameVerifier { _, _ -> true }
        }
    }

    fun originOf(url: String): String? = runCatching {
        val uri = URI(url)
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        "${uri.scheme}://${uri.host}$portPart"
    }.getOrNull()
}
