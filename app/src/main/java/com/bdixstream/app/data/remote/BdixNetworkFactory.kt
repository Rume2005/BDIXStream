package com.bdixstream.app.data.remote

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * URL sanitizer and uncapped high-throughput OkHttp factory tailored to Bangladesh BDIX FTP/HTTP servers:
 * - Uncapped OkHttp Dispatcher concurrency (256 global / 64 per host) for instant catalog sync & search.
 * - Custom HighThroughputSocketFactory with 1 MB TCP receive window & TCP_NODELAY for full gigabit BDIX speed.
 * - Zero artificial read/call timeouts on streaming sockets for uninterrupted high-bitrate 4K/BluRay playback.
 * - Safely percent-encodes spaces, brackets, and Unicode without double-encoding %XX sequences.
 * - Accepts self-signed / IP-mismatched certificates commonly deployed on BDIX HTTPS servers.
 */
object BdixNetworkFactory {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private const val TCP_RECV_BUFFER_BYTES = 4 * 1024 * 1024 // 4 MB TCP receive buffer for steady max BDIX speed
    private const val TCP_SEND_BUFFER_BYTES = 512 * 1024      // 512 KB TCP send buffer

    private val PERCENT_ENCODED_REGEX = Regex("""%[0-9A-Fa-f]{2}""")

    /**
     * SocketFactory tuned for steady maximum BDIX line-rate throughput (4 MB TCP receive window,
     * bandwidth-first performance preference, keep-alive, and TCP_NODELAY).
     */
    private class HighThroughputSocketFactory(
        private val delegate: SocketFactory = getDefault()
    ) : SocketFactory() {
        private fun tune(socket: Socket): Socket = socket.apply {
            runCatching { setPerformancePreferences(0, 1, 2) } // Prioritize bandwidth over latency/connect time
            runCatching { receiveBufferSize = TCP_RECV_BUFFER_BYTES }
            runCatching { sendBufferSize = TCP_SEND_BUFFER_BYTES }
            runCatching { tcpNoDelay = true }
            runCatching { keepAlive = true }
            runCatching { trafficClass = 0x10 }
        }

        override fun createSocket(): Socket = tune(delegate.createSocket())
        override fun createSocket(host: String?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(host, port, localHost, localPort))
        override fun createSocket(host: InetAddress?, port: Int): Socket = tune(delegate.createSocket(host, port))
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            tune(delegate.createSocket(address, port, localAddress, localPort))
    }

    /**
     * Normalizes raw BDIX HTTP/HTTPS/FTP URLs so ExoPlayer & OkHttp never fail on
     * spaces, square brackets ([1080p]), backslashes (\), `#`, filename `?` (e.g.
     * `Where Is Everybody?.mkv`), curly braces, or unescaped Unicode without double-encoding %XX.
     */
    fun normalizeMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("demo://", ignoreCase = true)) return trimmed

        val schemeSep = trimmed.indexOf("://")
        if (schemeSep <= 0) return trimmed

        val scheme = trimmed.substring(0, schemeSep)
        val afterScheme = trimmed.substring(schemeSep + 3).replace('\\', '/')
        val pathStart = afterScheme.indexOf('/')
        if (pathStart < 0) return "$scheme://$afterScheme"

        val authority = afterScheme.substring(0, pathStart)
        val rest = afterScheme.substring(pathStart)

        // Only split `?` as a query string when it looks like a real HTTP query (`?key=val`, `?C=N;O=D`),
        // NOT when `?` is a literal character inside a filename/folder like `Where Is Everybody?.mkv`!
        val queryIdx = findRealQueryStart(rest)
        val rawPath = if (queryIdx >= 0) rest.substring(0, queryIdx) else rest
        val query = if (queryIdx >= 0) rest.substring(queryIdx) else ""

        val encodedPath = encodePathPreservingPercent(rawPath)
        return "$scheme://$authority$encodedPath$query"
    }

    private fun findRealQueryStart(pathAndQuery: String): Int {
        val idx = pathAndQuery.indexOf('?')
        if (idx < 0) return -1
        val after = pathAndQuery.substring(idx + 1)
        if (after.isEmpty()) return -1
        // If there is a slash after `?` (e.g. `/Show?/Season 1/`) or it ends with a media extension (e.g. `?.mkv`),
        // the `?` is part of the filename/folder path, NOT an HTTP query!
        if (after.contains('/')) return -1
        val afterLower = after.lowercase()
        val trailingExt = afterLower.substringAfterLast('.', "")
        if (trailingExt in HttpDirectoryParser.VIDEO_EXTENSIONS ||
            trailingExt in HttpDirectoryParser.SUBTITLE_EXTENSIONS ||
            trailingExt in HttpDirectoryParser.AUDIO_EXTENSIONS ||
            trailingExt in HttpDirectoryParser.IMAGE_EXTENSIONS
        ) {
            return -1
        }
        return if (after.contains('=')) idx else -1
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
     * Uncapped high-concurrency OkHttpClient for CircleFTP API, Direct Link directory indexing,
     * live search, and poster downloads.
     */
    fun createApiClient(): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 256
            maxRequestsPerHost = 64
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .socketFactory(HighThroughputSocketFactory())
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(bdixHeaderInterceptor(isStreaming = false))
        applyLenientSsl(builder)
        return builder.build()
    }

    /**
     * Dedicated uncapped high-bandwidth OkHttpClient for ExoPlayer media streaming and multi-stream downloads:
     * - 4 MB TCP receive window + TCP_NODELAY + HTTP/1.1 + Connection: keep-alive + Accept-Encoding: identity
     * - High per-host concurrency (64 per host) & long-lived warm connection pool (10 min) to eliminate speed drops
     * - Zero read/call timeout cap so continuous multi-GB streams & downloads stay pinned at max ISP speed
     */
    fun createStreamingClient(): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 64
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .socketFactory(HighThroughputSocketFactory())
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(32, 10, TimeUnit.MINUTES))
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
