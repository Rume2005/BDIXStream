package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.parser.MediaMetadataParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.net.URI
import java.net.URLEncoder
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit

data class CrawlResult(
    val items: List<MediaItemEntity>,
    val episodes: List<EpisodeEntity>,
    val movieCount: Int,
    val seriesCount: Int
)

/**
 * Unified multi-protocol media indexer for BDIX servers:
 * - h5ai JSON & HTML indexes (DhakaFlix / SamOnline)
 * - Apache / Nginx / Caddy autoindex HTTP servers (FTPBD, CircleFTP, DiscoveryFTP, etc.)
 * - Emby / Jellyfin Media Server APIs (CTG Flix, Takdhum, RoarZone, etc.)
 * - Native FTP protocol via Apache Commons Net (ftp://...)
 * - HTML BDIX media portals
 * - Built-in Demo Sandbox
 */
class BdixMediaCrawler(private val baseClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun crawlServer(
        server: BdixServerEntity,
        maxDepth: Int = 3,
        maxItems: Int = 350,
        onProgress: (CrawlProgress) -> Unit = {}
    ): CrawlResult = withContext(Dispatchers.IO) {
        when (server.protocol) {
            ServerProtocol.DEMO_SANDBOX -> {
                val demo = DemoCatalogProvider.build(server.id, server.name)
                onProgress(
                    CrawlProgress(
                        serverId = server.id,
                        serverName = server.name,
                        currentDirectory = "Completed Demo Sync",
                        directoriesScanned = 7,
                        videosFound = demo.items.size,
                        isFinished = true
                    )
                )
                CrawlResult(
                    items = demo.items,
                    episodes = demo.episodes,
                    movieCount = demo.items.count { it.mediaType == MediaType.MOVIE },
                    seriesCount = demo.items.count { it.mediaType == MediaType.TV_SERIES }
                )
            }

            ServerProtocol.EMBY_JELLYFIN -> crawlEmbyJellyfin(server, maxItems, onProgress)
            ServerProtocol.FTP_NATIVE -> crawlNativeFtp(server, maxDepth, maxItems, onProgress)
            else -> crawlHttpIndex(server, maxDepth, maxItems, onProgress)
        }
    }

    private suspend fun crawlHttpIndex(
        server: BdixServerEntity,
        maxDepth: Int,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        val startUrl = if (server.baseUrl.endsWith("/")) server.baseUrl else "${server.baseUrl}/"
        queue.add(startUrl to 0)
        visited.add(startUrl)

        val discoveredVideos = mutableListOf<DiscoveredVideo>()
        var dirsScanned = 0
        val maxDirsToVisit = 160

        while (queue.isNotEmpty() && dirsScanned < maxDirsToVisit && discoveredVideos.size < maxItems) {
            currentCoroutineContext().ensureActive()
            val (dirUrl, depth) = queue.removeFirst()
            dirsScanned++

            onProgress(
                CrawlProgress(
                    serverId = server.id,
                    serverName = server.name,
                    currentDirectory = dirUrl.removePrefix(server.baseUrl).ifBlank { "/" },
                    directoriesScanned = dirsScanned,
                    videosFound = discoveredVideos.size
                )
            )

            val entries = fetchHttpDirectoryEntries(client, server, dirUrl)
            if (entries.isEmpty()) continue

            val subtitles = entries.filter { it.isSubtitle }
            val folderPoster = entries.firstOrNull {
                it.isImage && (
                    it.name.contains("poster", ignoreCase = true) ||
                        it.name.contains("folder", ignoreCase = true) ||
                        it.name.contains("cover", ignoreCase = true)
                    )
            }?.url ?: entries.firstOrNull { it.isImage }?.url

            // Register video files in this directory
            for (video in entries.filter { it.isVideo }) {
                if (discoveredVideos.size >= maxItems) break
                val videoStem = video.name.substringBeforeLast('.').lowercase()
                val matchedSub = subtitles.firstOrNull {
                    it.name.substringBeforeLast('.').lowercase().startsWith(videoStem)
                }?.url ?: subtitles.firstOrNull()?.url

                discoveredVideos += DiscoveredVideo(
                    fileName = video.name,
                    streamUrl = video.url,
                    folderUrl = dirUrl,
                    subtitleUrl = matchedSub,
                    posterUrl = video.inlinePosterUrl ?: folderPoster,
                    sizeBytes = video.sizeBytes,
                    inlineImdbRating = video.inlineImdbRating
                )
            }

            // Enqueue prioritized subdirectories
            if (depth < maxDepth) {
                val subDirs = entries
                    .filter { it.isDirectory && visited.add(it.url) }
                    .sortedByDescending { directoryPriorityScore(it.name) }

                for (sub in subDirs) {
                    queue.addLast(sub.url to (depth + 1))
                }
            }
        }

        val result = buildCatalogFromVideos(server, discoveredVideos)
        onProgress(
            CrawlProgress(
                serverId = server.id,
                serverName = server.name,
                currentDirectory = "Done",
                directoriesScanned = dirsScanned,
                videosFound = result.items.size,
                isFinished = true
            )
        )
        return result
    }

    private fun fetchHttpDirectoryEntries(
        client: OkHttpClient,
        server: BdixServerEntity,
        dirUrl: String
    ): List<DirectoryEntry> {
        // 1. Try h5ai POST API when protocol is H5AI_INDEX
        if (server.protocol == ServerProtocol.H5AI_INDEX) {
            val pathOnly = runCatching { URI(dirUrl).rawPath }.getOrNull()?.ifBlank { "/" } ?: "/"
            val payload = """{"action":"get","items":{"href":"$pathOnly","what":1}}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val h5aiEntries = runCatching {
                val req = Request.Builder()
                    .url(dirUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) BDIXStream/1.0")
                    .post(payload)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        HttpDirectoryParser.parseH5aiJson(resp.body?.string().orEmpty(), dirUrl)
                    } else emptyList()
                }
            }.getOrDefault(emptyList())
            if (h5aiEntries.isNotEmpty()) return h5aiEntries
        }

        // 2. Fallback to standard HTML directory listing / portal page parse
        return runCatching {
            val req = Request.Builder()
                .url(dirUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) BDIXStream/1.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val contentType = resp.header("Content-Type").orEmpty()
                if (!contentType.contains("html", ignoreCase = true) &&
                    !contentType.contains("text", ignoreCase = true) &&
                    contentType.isNotBlank()
                ) return emptyList()
                HttpDirectoryParser.parseHtmlListing(resp.body?.string().orEmpty(), resp.request.url.toString())
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun crawlNativeFtp(
        server: BdixServerEntity,
        maxDepth: Int,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val uri = URI(server.baseUrl.trim())
        val host = uri.host ?: return CrawlResult(emptyList(), emptyList(), 0, 0)
        val port = if (uri.port > 0) uri.port else 21
        val user = server.username?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = server.password ?: "bdixstream@local"
        val startPath = uri.path?.takeIf { it.isNotBlank() } ?: "/"

        val ftp = FTPClient()
        val discovered = mutableListOf<DiscoveredVideo>()
        var dirsScanned = 0

        try {
            ftp.connectTimeout = 6000
            ftp.defaultTimeout = 8000
            ftp.controlEncoding = "UTF-8"
            ftp.connect(host, port)
            if (!ftp.login(user, pass)) {
                throw IllegalStateException("FTP login failed (${ftp.replyCode})")
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)

            val visited = mutableSetOf(startPath)
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.add(startPath to 0)

            while (queue.isNotEmpty() && dirsScanned < 140 && discovered.size < maxItems) {
                currentCoroutineContext().ensureActive()
                val (path, depth) = queue.removeFirst()
                dirsScanned++

                onProgress(
                    CrawlProgress(
                        serverId = server.id,
                        serverName = server.name,
                        currentDirectory = path,
                        directoriesScanned = dirsScanned,
                        videosFound = discovered.size
                    )
                )

                val files = runCatching { ftp.listFiles(path) }.getOrDefault(emptyArray())
                val subtitles = files.filter { file ->
                    file.isFile && file.name.substringAfterLast('.', "").lowercase() in HttpDirectoryParser.SUBTITLE_EXTENSIONS
                }

                for (file in files) {
                    if (file.name == "." || file.name == "..") continue
                    val fullPath = if (path.endsWith("/")) "$path${file.name}" else "$path/${file.name}"
                    if (file.isFile) {
                        val ext = file.name.substringAfterLast('.', "").lowercase()
                        if (ext in HttpDirectoryParser.VIDEO_EXTENSIONS && discovered.size < maxItems) {
                            val stem = file.name.substringBeforeLast('.').lowercase()
                            val matchedSub = subtitles.firstOrNull {
                                it.name.substringBeforeLast('.').lowercase().startsWith(stem)
                            }
                            val subPath = matchedSub?.let {
                                if (path.endsWith("/")) "$path${it.name}" else "$path/${it.name}"
                            }
                            discovered += DiscoveredVideo(
                                fileName = file.name,
                                streamUrl = buildFtpUrl(host, port, fullPath, server.username, server.password),
                                folderUrl = buildFtpUrl(host, port, path, server.username, server.password),
                                subtitleUrl = subPath?.let { buildFtpUrl(host, port, it, server.username, server.password) },
                                posterUrl = null,
                                sizeBytes = file.size.takeIf { it > 0 },
                                inlineImdbRating = null
                            )
                        }
                    } else if (file.isDirectory && depth < maxDepth && visited.add(fullPath)) {
                        if (directoryPriorityScore(file.name) >= 0) {
                            queue.addLast(fullPath to (depth + 1))
                        }
                    }
                }
            }
        } finally {
            runCatching { if (ftp.isConnected) ftp.disconnect() }
        }

        val result = buildCatalogFromVideos(server, discovered)
        onProgress(
            CrawlProgress(
                serverId = server.id,
                serverName = server.name,
                currentDirectory = "Done",
                directoriesScanned = dirsScanned,
                videosFound = result.items.size,
                isFinished = true
            )
        )
        return result
    }

    private suspend fun crawlEmbyJellyfin(
        server: BdixServerEntity,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        val cleanBase = server.baseUrl.trimEnd('/')
        val authHeader = """MediaBrowser Client="BDIXStream", Device="Android", DeviceId="bdixstream-android", Version="1.0.0""""

        var token = server.apiToken
        var userId = server.embyUserId

        // Attempt authentication if credentials exist or discover public guest user
        if (token.isNullOrBlank() || userId.isNullOrBlank()) {
            val authInfo = authenticateEmby(client, cleanBase, authHeader, server.username, server.password)
            token = authInfo?.first
            userId = authInfo?.second
        }

        if (userId.isNullOrBlank()) {
            onProgress(
                CrawlProgress(
                    serverId = server.id,
                    serverName = server.name,
                    currentDirectory = "Login required for Emby/Jellyfin",
                    directoriesScanned = 1,
                    videosFound = 0,
                    isFinished = true,
                    errorMessage = "Provide Emby/Jellyfin username & password in server settings"
                )
            )
            return CrawlResult(emptyList(), emptyList(), 0, 0)
        }

        onProgress(
            CrawlProgress(
                serverId = server.id,
                serverName = server.name,
                currentDirectory = "Fetching Movies & TV Series...",
                directoriesScanned = 1,
                videosFound = 0
            )
        )

        val itemsUrl = "$cleanBase/Users/$userId/Items?IncludeItemTypes=Movie,Series&Recursive=true" +
            "&Fields=Overview,Genres,CommunityRating,ProductionYear,ProviderIds,Path,RunTimeTicks,MediaSources" +
            "&SortBy=DateCreated&SortOrder=Descending&Limit=$maxItems"

        val req = Request.Builder()
            .url(itemsUrl)
            .header("X-Emby-Authorization", authHeader)
            .apply { if (!token.isNullOrBlank()) header("X-Emby-Token", token) }
            .get()
            .build()

        val mediaItems = mutableListOf<MediaItemEntity>()
        val episodes = mutableListOf<EpisodeEntity>()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return CrawlResult(emptyList(), emptyList(), 0, 0)
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val arr = root["Items"]?.jsonArray ?: return CrawlResult(emptyList(), emptyList(), 0, 0)

            for (el in arr) {
                currentCoroutineContext().ensureActive()
                val obj = el.jsonObject
                val embyId = obj["Id"]?.jsonPrimitive?.content ?: continue
                val name = obj["Name"]?.jsonPrimitive?.content ?: continue
                val typeStr = obj["Type"]?.jsonPrimitive?.content ?: "Movie"
                val mediaType = if (typeStr.equals("Series", ignoreCase = true)) MediaType.TV_SERIES else MediaType.MOVIE
                val year = obj["ProductionYear"]?.jsonPrimitive?.intOrNull
                val rating = obj["CommunityRating"]?.jsonPrimitive?.doubleOrNull
                val overview = obj["Overview"]?.jsonPrimitive?.content
                val path = obj["Path"]?.jsonPrimitive?.content ?: name
                val genres = obj["Genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }
                    ?.ifEmpty { listOf("Uncategorized") } ?: listOf("Uncategorized")
                val imdbId = obj["ProviderIds"]?.jsonObject?.get("Imdb")?.jsonPrimitive?.content
                val runtimeTicks = obj["RunTimeTicks"]?.jsonPrimitive?.longOrNull
                val runtimeMins = runtimeTicks?.let { (it / 600_000_000L).toInt() }

                val parsedHints = MediaMetadataParser.parse(name, path, rating)
                val tokenQuery = if (!token.isNullOrBlank()) "&api_key=$token" else ""
                val posterUrl = "$cleanBase/Items/$embyId/Images/Primary?maxWidth=480$tokenQuery"
                val backdropUrl = "$cleanBase/Items/$embyId/Images/Backdrop?maxWidth=960$tokenQuery"
                val streamUrl = "$cleanBase/Videos/$embyId/stream?static=true$tokenQuery"
                val itemId = MediaMetadataParser.deterministicId(server.id, embyId)

                var seasonCount = 0
                var epCount = 0
                var firstEpUrl = streamUrl

                if (mediaType == MediaType.TV_SERIES) {
                    val seriesEps = fetchEmbyEpisodes(client, cleanBase, authHeader, token, userId, embyId, itemId, server.id)
                    episodes += seriesEps
                    epCount = seriesEps.size
                    seasonCount = seriesEps.map { it.seasonNumber }.distinct().size
                    firstEpUrl = seriesEps.firstOrNull()?.streamUrl ?: streamUrl
                }

                mediaItems += MediaItemEntity(
                    id = itemId,
                    serverId = server.id,
                    serverName = server.name,
                    title = name,
                    originalFileName = path.substringAfterLast('/').ifBlank { name },
                    mediaType = mediaType,
                    streamUrl = firstEpUrl,
                    folderUrl = "$cleanBase/web/index.html#!/item?id=$embyId",
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    language = parsedHints.language,
                    genres = genres.joinToString(", "),
                    primaryGenre = genres.first(),
                    releaseYear = year ?: parsedHints.releaseYear,
                    imdbRating = rating ?: parsedHints.imdbRating,
                    imdbId = imdbId ?: parsedHints.imdbId,
                    overview = overview,
                    quality = parsedHints.quality ?: "HD",
                    runtimeMinutes = runtimeMins,
                    seasonCount = seasonCount,
                    episodeCount = epCount,
                    metadataEnriched = rating != null && genres.first() != "Uncategorized"
                )
            }
        }

        onProgress(
            CrawlProgress(
                serverId = server.id,
                serverName = server.name,
                currentDirectory = "Done",
                directoriesScanned = 1,
                videosFound = mediaItems.size,
                isFinished = true
            )
        )

        return CrawlResult(
            items = mediaItems,
            episodes = episodes,
            movieCount = mediaItems.count { it.mediaType == MediaType.MOVIE },
            seriesCount = mediaItems.count { it.mediaType == MediaType.TV_SERIES }
        )
    }

    private fun authenticateEmby(
        client: OkHttpClient,
        cleanBase: String,
        authHeader: String,
        username: String?,
        password: String?
    ): Pair<String, String>? {
        // 1. If username provided, authenticate by name
        if (!username.isNullOrBlank()) {
            val payload = """{"Username":"$username","Pw":"${password.orEmpty()}"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val res = runCatching {
                val req = Request.Builder()
                    .url("$cleanBase/Users/AuthenticateByName")
                    .header("X-Emby-Authorization", authHeader)
                    .post(payload)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val tok = obj["AccessToken"]?.jsonPrimitive?.content ?: return null
                    val uid = obj["User"]?.jsonObject?.get("Id")?.jsonPrimitive?.content ?: return null
                    tok to uid
                }
            }.getOrNull()
            if (res != null) return res
        }

        // 2. Try public passwordless user (common on BDIX Emby servers)
        return runCatching {
            val req = Request.Builder()
                .url("$cleanBase/Users/Public")
                .header("X-Emby-Authorization", authHeader)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val users = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                val guest = users.firstOrNull {
                    it.jsonObject["HasPassword"]?.jsonPrimitive?.content == "false"
                }?.jsonObject ?: users.firstOrNull()?.jsonObject ?: return null
                val guestName = guest["Name"]?.jsonPrimitive?.content ?: return null
                val payload = """{"Username":"$guestName","Pw":""}"""
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val loginReq = Request.Builder()
                    .url("$cleanBase/Users/AuthenticateByName")
                    .header("X-Emby-Authorization", authHeader)
                    .post(payload)
                    .build()
                client.newCall(loginReq).execute().use { loginResp ->
                    if (!loginResp.isSuccessful) return null
                    val obj = json.parseToJsonElement(loginResp.body?.string().orEmpty()).jsonObject
                    val tok = obj["AccessToken"]?.jsonPrimitive?.content ?: return null
                    val uid = obj["User"]?.jsonObject?.get("Id")?.jsonPrimitive?.content ?: return null
                    tok to uid
                }
            }
        }.getOrNull()
    }

    private fun fetchEmbyEpisodes(
        client: OkHttpClient,
        cleanBase: String,
        authHeader: String,
        token: String?,
        userId: String,
        seriesEmbyId: String,
        mediaItemId: String,
        serverId: String
    ): List<EpisodeEntity> {
        return runCatching {
            val url = "$cleanBase/Shows/$seriesEmbyId/Episodes?UserId=$userId&Fields=Path&Limit=200"
            val req = Request.Builder()
                .url(url)
                .header("X-Emby-Authorization", authHeader)
                .apply { if (!token.isNullOrBlank()) header("X-Emby-Token", token) }
                .get()
                .build()
            val tokenQuery = if (!token.isNullOrBlank()) "&api_key=$token" else ""
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = json.parseToJsonElement(resp.body?.string().orEmpty())
                    .jsonObject["Items"]?.jsonArray ?: return emptyList()
                arr.mapIndexedNotNull { idx, el ->
                    val obj = el.jsonObject
                    val epId = obj["Id"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                    val seasonNum = obj["ParentIndexNumber"]?.jsonPrimitive?.intOrNull ?: 1
                    val epNum = obj["IndexNumber"]?.jsonPrimitive?.intOrNull ?: (idx + 1)
                    val epName = obj["Name"]?.jsonPrimitive?.content ?: "Episode $epNum"
                    EpisodeEntity(
                        id = MediaMetadataParser.deterministicId(serverId, epId),
                        mediaItemId = mediaItemId,
                        serverId = serverId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        title = epName,
                        streamUrl = "$cleanBase/Videos/$epId/stream?static=true$tokenQuery",
                        fileName = obj["Path"]?.jsonPrimitive?.content?.substringAfterLast('/') ?: epName,
                        quality = "HD"
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun buildCatalogFromVideos(
        server: BdixServerEntity,
        videos: List<DiscoveredVideo>
    ): CrawlResult {
        val movies = mutableListOf<MediaItemEntity>()
        val seriesBuckets = linkedMapOf<String, MutableList<Pair<DiscoveredVideo, com.bdixstream.app.data.parser.ParsedMediaInfo>>>()

        for (video in videos) {
            val parsed = MediaMetadataParser.parse(
                fileName = video.fileName,
                fullUrlOrPath = video.streamUrl,
                inlineImdbRating = video.inlineImdbRating
            )
            if (parsed.mediaType == MediaType.TV_SERIES) {
                val seriesKey = parsed.cleanTitle.lowercase().trim()
                seriesBuckets.getOrPut(seriesKey) { mutableListOf() }.add(video to parsed)
            } else {
                val id = MediaMetadataParser.deterministicId(
                    server.id,
                    "movie",
                    parsed.cleanTitle,
                    parsed.releaseYear?.toString().orEmpty(),
                    video.streamUrl
                )
                movies += MediaItemEntity(
                    id = id,
                    serverId = server.id,
                    serverName = server.name,
                    title = parsed.cleanTitle,
                    originalFileName = video.fileName,
                    mediaType = MediaType.MOVIE,
                    streamUrl = video.streamUrl,
                    folderUrl = video.folderUrl,
                    subtitleUrl = video.subtitleUrl,
                    posterUrl = video.posterUrl,
                    language = parsed.language,
                    genres = parsed.genres.joinToString(", "),
                    primaryGenre = parsed.genres.firstOrNull() ?: "Uncategorized",
                    releaseYear = parsed.releaseYear,
                    imdbRating = parsed.imdbRating,
                    imdbId = parsed.imdbId,
                    quality = parsed.quality,
                    fileSizeBytes = video.sizeBytes
                )
            }
        }

        val seriesItems = mutableListOf<MediaItemEntity>()
        val allEpisodes = mutableListOf<EpisodeEntity>()

        for ((_, entries) in seriesBuckets) {
            val firstVideo = entries.first().first
            val firstParsed = entries.first().second
            val seriesId = MediaMetadataParser.deterministicId(server.id, "series", firstParsed.cleanTitle)

            val sortedEps = entries
                .sortedWith(compareBy({ it.second.seasonNumber ?: 1 }, { it.second.episodeNumber ?: 1 }, { it.first.fileName }))
                .mapIndexed { index, (vid, parsed) ->
                    val sNum = parsed.seasonNumber ?: 1
                    val eNum = parsed.episodeNumber ?: (index + 1)
                    EpisodeEntity(
                        id = MediaMetadataParser.deterministicId(seriesId, "s$sNum", "e$eNum", vid.streamUrl),
                        mediaItemId = seriesId,
                        serverId = server.id,
                        seasonNumber = sNum,
                        episodeNumber = eNum,
                        title = parsed.episodeTitle ?: "Episode $eNum",
                        streamUrl = vid.streamUrl,
                        subtitleUrl = vid.subtitleUrl,
                        fileName = vid.fileName,
                        quality = parsed.quality,
                        fileSizeBytes = vid.sizeBytes
                    )
                }

            val bestPoster = entries.firstNotNullOfOrNull { it.first.posterUrl }
            val bestYear = entries.firstNotNullOfOrNull { it.second.releaseYear }
            val bestRating = entries.firstNotNullOfOrNull { it.second.imdbRating }
            val bestImdbId = entries.firstNotNullOfOrNull { it.second.imdbId }
            val bestQuality = entries.firstNotNullOfOrNull { it.second.quality }
            val allGenres = entries.flatMap { it.second.genres }.distinct().filter { it != "Uncategorized" }
                .ifEmpty { listOf("Uncategorized") }

            seriesItems += MediaItemEntity(
                id = seriesId,
                serverId = server.id,
                serverName = server.name,
                title = firstParsed.cleanTitle,
                originalFileName = firstVideo.fileName,
                mediaType = MediaType.TV_SERIES,
                streamUrl = sortedEps.firstOrNull()?.streamUrl ?: firstVideo.streamUrl,
                folderUrl = firstVideo.folderUrl,
                subtitleUrl = sortedEps.firstOrNull()?.subtitleUrl,
                posterUrl = bestPoster,
                language = firstParsed.language,
                genres = allGenres.joinToString(", "),
                primaryGenre = allGenres.first(),
                releaseYear = bestYear,
                imdbRating = bestRating,
                imdbId = bestImdbId,
                quality = bestQuality,
                seasonCount = sortedEps.map { it.seasonNumber }.distinct().size,
                episodeCount = sortedEps.size
            )
            allEpisodes += sortedEps
        }

        val combined = (movies + seriesItems).distinctBy { it.id }
        return CrawlResult(
            items = combined,
            episodes = allEpisodes.distinctBy { it.id },
            movieCount = movies.size,
            seriesCount = seriesItems.size
        )
    }

    private fun directoryPriorityScore(dirName: String): Int {
        val lower = dirName.lowercase()
        val blocked = listOf("software", "games", "pc game", "android", "driver", "os", "windows", "ebook", "mp3", "music", "tutorial")
        if (blocked.any { lower.contains(it) }) return -10

        var score = 1
        val highPriority = listOf(
            "movie", "series", "tv", "hindi", "english", "bangla", "korean", "anime",
            "south", "hollywood", "bollywood", "dual", "2026", "2025", "2024", "2023", "season"
        )
        for (keyword in highPriority) {
            if (lower.contains(keyword)) score += 5
        }
        return score
    }

    private fun buildFtpUrl(
        host: String,
        port: Int,
        remotePath: String,
        username: String?,
        password: String?
    ): String {
        val encodedPath = remotePath.split("/").joinToString("/") { seg ->
            if (seg.isEmpty()) "" else URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        val auth = if (!username.isNullOrBlank()) {
            val u = URLEncoder.encode(username, "UTF-8")
            val p = URLEncoder.encode(password.orEmpty(), "UTF-8")
            "$u:$p@"
        } else ""
        val portPart = if (port != 21) ":$port" else ""
        return "ftp://$auth$host$portPart$encodedPath"
    }

    private data class DiscoveredVideo(
        val fileName: String,
        val streamUrl: String,
        val folderUrl: String,
        val subtitleUrl: String?,
        val posterUrl: String?,
        val sizeBytes: Long?,
        val inlineImdbRating: Double?
    )
}
