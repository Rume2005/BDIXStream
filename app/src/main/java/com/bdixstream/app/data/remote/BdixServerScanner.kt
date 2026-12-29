package com.bdixstream.app.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Probes BDIX servers (DhakaFlix h5ai, CircleFTP REST API, HTTP AutoIndex, Emby/Jellyfin, Native FTP)
 * with low-RAM bounded body reads and gathers latency, IP, engine, banner, and root directories.
 */
class BdixServerScanner(private val baseClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun probeServer(server: BdixServerEntity, timeoutMs: Int): BdixServerEntity =
        withContext(Dispatchers.IO) {
            if (server.isDemo || server.protocol == ServerProtocol.DEMO_SANDBOX) {
                return@withContext server.copy(
                    status = ServerStatus.ONLINE,
                    latencyMs = 999L,
                    resolvedIp = "127.0.0.1",
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = null
                )
            }

            val normalizedBase = BdixNetworkFactory.normalizeMediaUrl(server.baseUrl.trim())
            val uri = runCatching { URI(normalizedBase) }.getOrNull()
                ?: return@withContext server.copy(
                    status = ServerStatus.ERROR,
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = "Invalid server URL"
                )

            val host = uri.host ?: return@withContext server.copy(
                status = ServerStatus.ERROR,
                lastCheckedAt = System.currentTimeMillis(),
                lastError = "Missing hostname"
            )

            val resolvedIp = runCatching { InetAddress.getByName(host).hostAddress }.getOrNull()

            if (uri.scheme.equals("ftp", ignoreCase = true) || server.protocol == ServerProtocol.FTP_NATIVE) {
                return@withContext probeFtpServer(server, uri, resolvedIp, timeoutMs)
            }

            val client = baseClient.newBuilder()
                .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .build()

            val startNs = System.nanoTime()

            // 1. CircleFTP REST API probe
            if (server.protocol == ServerProtocol.CIRCLEFTP_API ||
                normalizedBase.contains(":5000/api", ignoreCase = true) ||
                host.contains("circleftp", ignoreCase = true)
            ) {
                val circleResult = tryProbeCircleFtp(client, server, normalizedBase, resolvedIp, startNs)
                if (circleResult != null) return@withContext circleResult
            }

            // 2. Emby / Jellyfin probe
            if (server.protocol == ServerProtocol.EMBY_JELLYFIN || uri.port == 8096 || uri.port == 8920) {
                val embyResult = tryProbeEmby(client, server, normalizedBase, resolvedIp, startNs)
                if (embyResult != null) return@withContext embyResult
            }

            // 3. Direct h5ai POST probe first for known h5ai servers (much faster & accurate on DhakaFlix)
            if (server.protocol == ServerProtocol.H5AI_INDEX) {
                val h5aiEntries = probeH5aiRoot(client, normalizedBase)
                if (h5aiEntries.isNotEmpty()) {
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val rootDirs = h5aiEntries.filter { it.isDirectory }.map { it.name }.take(14)
                    return@withContext server.copy(
                        protocol = ServerProtocol.H5AI_INDEX,
                        status = ServerStatus.ONLINE,
                        latencyMs = latencyMs,
                        resolvedIp = resolvedIp,
                        serverSoftware = "BDIX HTTP • h5ai Index",
                        serverBanner = server.name,
                        rootDirectoriesJson = json.encodeToString(rootDirs),
                        lastCheckedAt = System.currentTimeMillis(),
                        lastError = null
                    )
                }
            }

            // 4. General HTTP GET probe (bounded 128 KB body read to keep RAM low)
            try {
                val request = Request.Builder()
                    .url(normalizedBase)
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val serverHeader = response.header("Server")
                    val code = response.code

                    if (code == 401 || code == 403) {
                        return@withContext server.copy(
                            status = ServerStatus.AUTH_REQUIRED,
                            latencyMs = latencyMs,
                            resolvedIp = resolvedIp,
                            serverSoftware = serverHeader ?: server.serverSoftware,
                            lastCheckedAt = System.currentTimeMillis(),
                            lastError = "HTTP $code Authentication required"
                        )
                    }

                    if (code !in 200..399) {
                        return@withContext server.copy(
                            status = ServerStatus.OFFLINE,
                            latencyMs = latencyMs,
                            resolvedIp = resolvedIp,
                            serverSoftware = serverHeader,
                            lastCheckedAt = System.currentTimeMillis(),
                            lastError = "HTTP $code"
                        )
                    }

                    val bodySnippet = readCappedString(response.body, 128 * 1024)
                    val title = HttpDirectoryParser.extractHtmlTitle(bodySnippet)

                    if (bodySnippet.contains("Emby", ignoreCase = true) ||
                        bodySnippet.contains("Jellyfin", ignoreCase = true)
                    ) {
                        val embyProbe = tryProbeEmby(client, server, normalizedBase, resolvedIp, startNs)
                        if (embyProbe != null) return@withContext embyProbe
                    }

                    val isH5ai = HttpDirectoryParser.isH5aiHtml(bodySnippet) ||
                        server.protocol == ServerProtocol.H5AI_INDEX
                    var rootDirs = emptyList<String>()
                    var detectedProtocol = when {
                        isH5ai -> ServerProtocol.H5AI_INDEX
                        HttpDirectoryParser.isDirectoryListingHtml(bodySnippet) -> ServerProtocol.HTTP_DIRECTORY
                        else -> ServerProtocol.HTML_PORTAL
                    }

                    if (isH5ai) {
                        val h5aiEntries = probeH5aiRoot(client, response.request.url.toString())
                        if (h5aiEntries.isNotEmpty()) {
                            detectedProtocol = ServerProtocol.H5AI_INDEX
                            rootDirs = h5aiEntries.filter { it.isDirectory }.map { it.name }.take(14)
                        }
                    }

                    if (rootDirs.isEmpty()) {
                        val parsed = HttpDirectoryParser.parseHtmlListing(bodySnippet, response.request.url.toString())
                        rootDirs = parsed.filter { it.isDirectory }.map { it.name }.take(14)
                        if (rootDirs.isEmpty()) {
                            rootDirs = parsed.map { it.name }.take(10)
                        }
                    }

                    val softwareLabel = buildString {
                        append(serverHeader ?: "HTTP Server")
                        when (detectedProtocol) {
                            ServerProtocol.H5AI_INDEX -> append(" • h5ai")
                            ServerProtocol.HTTP_DIRECTORY -> append(" • AutoIndex")
                            ServerProtocol.HTML_PORTAL -> append(" • Media Portal")
                            else -> Unit
                        }
                    }

                    return@withContext server.copy(
                        protocol = detectedProtocol,
                        status = ServerStatus.ONLINE,
                        latencyMs = latencyMs,
                        resolvedIp = resolvedIp,
                        serverSoftware = softwareLabel,
                        serverBanner = title ?: server.name,
                        rootDirectoriesJson = json.encodeToString(rootDirs),
                        lastCheckedAt = System.currentTimeMillis(),
                        lastError = null
                    )
                }
            } catch (e: Exception) {
                return@withContext server.copy(
                    status = ServerStatus.OFFLINE,
                    latencyMs = null,
                    resolvedIp = resolvedIp,
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = e.message?.take(120) ?: "Connection timed out"
                )
            }
        }

    private fun tryProbeCircleFtp(
        client: OkHttpClient,
        server: BdixServerEntity,
        normalizedBase: String,
        resolvedIp: String?,
        startNs: Long
    ): BdixServerEntity? {
        val apiBase = when {
            normalizedBase.trimEnd('/').endsWith("/api", ignoreCase = true) -> normalizedBase.trimEnd('/')
            normalizedBase.contains(":5000") -> "${normalizedBase.trimEnd('/')}/api"
            else -> "${BdixNetworkFactory.originOf(normalizedBase) ?: normalizedBase.trimEnd('/')}:5000/api"
        }
        return runCatching {
            val req = Request.Builder()
                .url("$apiBase/posts?order=desc&limit=5")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = readCappedString(resp.body, 128 * 1024)
                val obj = json.parseToJsonElement(raw).jsonObject
                val posts = obj["posts"]?.jsonArray ?: return null
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                server.copy(
                    baseUrl = apiBase,
                    protocol = ServerProtocol.CIRCLEFTP_API,
                    status = ServerStatus.ONLINE,
                    latencyMs = latencyMs,
                    resolvedIp = resolvedIp,
                    serverSoftware = "CircleFTP REST API v2",
                    serverBanner = "CircleFTP (${posts.size}+ recent uploads ready)",
                    rootDirectoriesJson = json.encodeToString(listOf("Movies", "TV Series", "Hindi", "English", "Bangla")),
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = null
                )
            }
        }.getOrNull()
    }

    private fun tryProbeEmby(
        client: OkHttpClient,
        server: BdixServerEntity,
        normalizedBase: String,
        resolvedIp: String?,
        startNs: Long
    ): BdixServerEntity? {
        return runCatching {
            val cleanBase = normalizedBase.trimEnd('/')
            val req = Request.Builder()
                .url("$cleanBase/System/Info/Public")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = readCappedString(resp.body, 64 * 1024)
                val obj = json.parseToJsonElement(raw).jsonObject
                val serverName = obj["ServerName"]?.jsonPrimitive?.content ?: server.name
                val version = obj["Version"]?.jsonPrimitive?.content
                val productName = obj["ProductName"]?.jsonPrimitive?.content ?: "Emby/Jellyfin"
                val latency = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

                server.copy(
                    protocol = ServerProtocol.EMBY_JELLYFIN,
                    status = ServerStatus.ONLINE,
                    latencyMs = latency,
                    resolvedIp = resolvedIp,
                    serverSoftware = listOfNotNull(productName, version).joinToString(" "),
                    serverBanner = serverName,
                    rootDirectoriesJson = json.encodeToString(listOf("Movies", "TV Series")),
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = null
                )
            }
        }.getOrNull()
    }

    private fun probeH5aiRoot(client: OkHttpClient, baseUrl: String): List<DirectoryEntry> {
        return runCatching {
            val urlWithSlash = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            val targetPath = runCatching { URI(urlWithSlash).rawPath }.getOrNull()?.ifBlank { "/" } ?: "/"
            val body = """{"action":"get","items":{"href":"$targetPath","what":1}}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url(urlWithSlash)
                .header("Content-Type", "application/json")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                HttpDirectoryParser.parseH5aiJson(readCappedString(resp.body, 256 * 1024), urlWithSlash)
            }
        }.getOrDefault(emptyList())
    }

    private fun probeFtpServer(
        server: BdixServerEntity,
        uri: URI,
        resolvedIp: String?,
        timeoutMs: Int
    ): BdixServerEntity {
        val ftp = FTPClient()
        val startNs = System.nanoTime()
        return try {
            ftp.connectTimeout = timeoutMs
            ftp.defaultTimeout = timeoutMs
            ftp.controlEncoding = "UTF-8"
            ftp.isRemoteVerificationEnabled = false
            val port = if (uri.port > 0) uri.port else 21
            ftp.connect(uri.host, port)
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val welcome = ftp.replyString?.trim()?.take(120)

            val user = server.username?.takeIf { it.isNotBlank() } ?: "anonymous"
            val pass = server.password ?: "bdixstream@local"
            val loggedIn = ftp.login(user, pass)
            if (!loggedIn) {
                return server.copy(
                    protocol = ServerProtocol.FTP_NATIVE,
                    status = ServerStatus.AUTH_REQUIRED,
                    latencyMs = latencyMs,
                    resolvedIp = resolvedIp,
                    serverBanner = welcome,
                    lastCheckedAt = System.currentTimeMillis(),
                    lastError = "FTP login rejected (${ftp.replyCode})"
                )
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            val systemType = runCatching { ftp.systemType }.getOrNull() ?: "FTP Server"
            val startPath = uri.path?.takeIf { it.isNotBlank() } ?: "/"
            val rootDirs = runCatching {
                ftp.listFiles(startPath)
                    .filter { it.isDirectory && it.name != "." && it.name != ".." }
                    .map { it.name }
                    .take(14)
            }.getOrDefault(emptyList())

            server.copy(
                protocol = ServerProtocol.FTP_NATIVE,
                status = ServerStatus.ONLINE,
                latencyMs = latencyMs,
                resolvedIp = resolvedIp,
                serverSoftware = "FTP • $systemType",
                serverBanner = welcome ?: server.name,
                rootDirectoriesJson = json.encodeToString(rootDirs),
                lastCheckedAt = System.currentTimeMillis(),
                lastError = null
            )
        } catch (e: Exception) {
            server.copy(
                protocol = ServerProtocol.FTP_NATIVE,
                status = ServerStatus.OFFLINE,
                latencyMs = null,
                resolvedIp = resolvedIp,
                lastCheckedAt = System.currentTimeMillis(),
                lastError = e.message?.take(120) ?: "FTP connection failed"
            )
        } finally {
            runCatching { if (ftp.isConnected) ftp.disconnect() }
        }
    }

    suspend fun fetchNetworkDiagnostics(context: Context): NetworkDiagnostics =
        withContext(Dispatchers.IO) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(network)
            val connType = when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Connected"
            }

            val localIp = findLocalIpv4() ?: "Unavailable"

            var publicIp: String? = null
            var ispName: String? = null
            var city: String? = null
            var country: String? = null
            var asn: String? = null
            var isBd = false

            runCatching {
                val client = baseClient.newBuilder()
                    .connectTimeout(3000, TimeUnit.MILLISECONDS)
                    .readTimeout(3000, TimeUnit.MILLISECONDS)
                    .build()
                val req = Request.Builder()
                    .url("https://ipwho.is/")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = json.parseToJsonElement(readCappedString(resp.body, 32 * 1024)).jsonObject
                        publicIp = root["ip"]?.jsonPrimitive?.content
                        city = root["city"]?.jsonPrimitive?.content
                        country = root["country"]?.jsonPrimitive?.content
                        val countryCode = root["country_code"]?.jsonPrimitive?.content
                        isBd = countryCode.equals("BD", ignoreCase = true)
                        val conn = root["connection"]?.jsonObject
                        ispName = conn?.get("isp")?.jsonPrimitive?.content
                            ?: conn?.get("org")?.jsonPrimitive?.content
                        asn = conn?.get("asn")?.jsonPrimitive?.content?.let { "AS$it" }
                    }
                }
            }

            NetworkDiagnostics(
                connectionType = connType,
                localIp = localIp,
                publicIp = publicIp,
                ispName = ispName,
                city = city,
                country = country,
                asn = asn,
                isBangladeshIp = isBd,
                checkedAt = System.currentTimeMillis()
            )
        }

    private fun findLocalIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()

    companion object {
        fun readCappedString(body: ResponseBody?, maxBytes: Int): String {
            if (body == null) return ""
            return runCatching {
                val source = body.source()
                source.request(maxBytes.toLong())
                val buffer = source.buffer
                val toRead = minOf(buffer.size, maxBytes.toLong())
                buffer.clone().readUtf8(toRead)
            }.getOrDefault("")
        }
    }
}
