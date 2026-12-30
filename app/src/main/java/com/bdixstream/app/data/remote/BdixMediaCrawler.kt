package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.parser.MediaMetadataParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit

data class CrawlResult(
    val items: List<MediaItemEntity>,
    val episodes: List<EpisodeEntity>,
    val movieCount: Int,
    val seriesCount: Int
)

data class ResolvedStream(
    val playableUrl: String,
    val subtitleTracks: List<ExternalTrack> = emptyList(),
    val audioTracks: List<ExternalTrack> = emptyList(),
    val diagnosticNote: String? = null
)

data class PostDetailResult(
    val updatedItem: MediaItemEntity,
    val episodes: List<EpisodeEntity>
)

/**
 * Real-time BDIX FTP & Media Crawler + Live CircleFTP API Client + Multi-Audio/Subtitle FTP Scanner:
 * - CircleFTP (`http://new.circleftp.net/` -> `:5000/api/posts`):
 *   - Real-time movies (`type=singleVideo`) & TV series (`type=series`), ignoring games/software (`singleFile`/`multiFile`)
 *   - Live API search (`?searchTerm=...&order=desc`)
 *   - On-demand real-time post detail (`/api/posts/{id}`) resolving exact stream URLs, seasons (`seasonName`), and episodes
 * - DhakaFlix h5ai shares, Apache/Nginx autoindex, Emby/Jellyfin, and native `ftp://`
 * - Multi-subtitle (`.srt`, `.vtt`, `.ass`, `.ssa`) & multi-audio (`.mka`, `.ac3`, `.aac`, `.mp3`, `.flac`) FTP folder discovery
 */
class BdixMediaCrawler(
    private val baseClient: OkHttpClient,
    private val streamingClient: OkHttpClient = baseClient
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun crawlServer(
        server: BdixServerEntity,
        maxDepth: Int = 3,
        maxItems: Int = 200,
        onProgress: (CrawlProgress) -> Unit = {}
    ): CrawlResult = withContext(Dispatchers.IO) {
        when (server.protocol) {
            ServerProtocol.CIRCLEFTP_API -> crawlCircleFtpApi(server, maxItems, onProgress)
            ServerProtocol.EMBY_JELLYFIN -> crawlEmbyJellyfin(server, maxItems, onProgress)
            ServerProtocol.FTP_NATIVE -> crawlNativeFtp(server, maxDepth, maxItems, onProgress)
            else -> crawlHttpIndex(server, maxDepth, maxItems, onProgress)
        }
    }

    /**
     * Real-time CircleFTP live search (`GET /api/posts?searchTerm=<q>&order=desc`)
     * so users can discover and play ANY movie or TV series hosted on http://new.circleftp.net/.
     */
    suspend fun searchCircleFtpLive(
        server: BdixServerEntity,
        query: String
    ): List<MediaItemEntity> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext emptyList()
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = apiBase.removeSuffix("/api") + "/uploads/"
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val url = "$apiBase/posts?searchTerm=$encoded&order=desc"

        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        runCatching {
            val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = BdixServerScanner.readCappedString(resp.body, 1536 * 1024)
                val posts = json.parseToJsonElement(raw).jsonObject["posts"]?.jsonArray ?: return@use emptyList()
                posts.mapNotNull { el ->
                    parseCircleFtpSummaryItem(server, apiBase, uploadsBase, el.jsonObject)
                }.distinctBy { it.id }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Real-time CircleFTP post detail fetch (`GET /api/posts/{id}`):
     * Loads fresh direct stream links for movies OR complete Season/Episode list for TV Series.
     */
    suspend fun fetchCircleFtpPostDetail(
        server: BdixServerEntity,
        item: MediaItemEntity
    ): PostDetailResult? = withContext(Dispatchers.IO) {
        val postId = item.remotePostId
            ?: item.folderUrl.substringAfter("/posts/", "").substringBefore("?").takeIf { it.isNotBlank() }
            ?: return@withContext null

        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = apiBase.removeSuffix("/api") + "/uploads/"
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        runCatching {
            val req = Request.Builder()
                .url("$apiBase/posts/$postId")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = BdixServerScanner.readCappedString(resp.body, 1024 * 1024)
                val postObj = json.parseToJsonElement(raw).jsonObject
                parseCircleFtpDetailIntoResult(server, apiBase, uploadsBase, item, postObj)
            }
        }.getOrNull()
    }

    /**
     * Resolves a stream URL in real time right before Media3 ExoPlayer plays it:
     * 1. If the URL is a CircleFTP `/api/posts/{id}` placeholder, resolves the live direct video URL first.
     * 2. Normalizes spaces/brackets (`[1080p]`) without double-encoding.
     * 3. Follows redirects and verifies non-HTML video stream via `Range: bytes=0-1`.
     * 4. Inspects the video's parent FTP/HTTP directory in real time to discover ALL available
     *    multiple subtitle files (`.srt`, `.vtt`, `.ass`, `.ssa`) and external audio files
     *    (`.mka`, `.ac3`, `.aac`, `.mp3`, `.flac`) hosted alongside the video!
     */
    suspend fun resolvePlayableStream(
        rawUrl: String,
        existingSubtitles: List<ExternalTrack> = emptyList(),
        existingAudioTracks: List<ExternalTrack> = emptyList()
    ): ResolvedStream = withContext(Dispatchers.IO) {
        var candidateUrl = BdixNetworkFactory.normalizeMediaUrl(rawUrl)

        // Step 1: If this is a CircleFTP post API link (not yet resolved to direct video link), resolve it live!
        if (candidateUrl.contains("/api/posts/", ignoreCase = true)) {
            val liveDirect = resolveDirectLinkFromCirclePostUrl(candidateUrl)
            if (liveDirect != null) {
                candidateUrl = liveDirect
            }
        }

        if (candidateUrl.startsWith("ftp://", ignoreCase = true)) {
            val ftpTracks = scanFtpParentDirectoryForTracks(candidateUrl)
            return@withContext ResolvedStream(
                playableUrl = candidateUrl,
                subtitleTracks = (existingSubtitles + ftpTracks.first).distinctBy { it.url },
                audioTracks = (existingAudioTracks + ftpTracks.second).distinctBy { it.url }
            )
        }

        if (candidateUrl.startsWith("http://127.0.0.1", ignoreCase = true)) {
            return@withContext ResolvedStream(candidateUrl, existingSubtitles, existingAudioTracks)
        }

        var resolvedUrl = candidateUrl
        var diagnosticNote: String? = null
        val discoveredSubs = existingSubtitles.toMutableList()
        val discoveredAudio = existingAudioTracks.toMutableList()

        // Step 2: Fast Range 0-1 pre-flight check + redirect follow + HTML directory unwrap
        runCatching {
            val req = Request.Builder()
                .url(candidateUrl)
                .header("Range", "bytes=0-1")
                .get()
                .build()
            streamingClient.newCall(req).execute().use { resp ->
                val finalUrl = BdixNetworkFactory.normalizeMediaUrl(resp.request.url.toString())
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val code = resp.code

                if (code in 200..299 && !contentType.contains("text/html")) {
                    resolvedUrl = finalUrl
                } else if (code in 200..299 && contentType.contains("text/html")) {
                    val html = BdixServerScanner.readCappedString(resp.body, 256 * 1024)
                    val entries = HttpDirectoryParser.parseHtmlListing(html, finalUrl)
                    val video = entries.firstOrNull { it.isVideo }
                    entries.filter { it.isSubtitle }.forEach {
                        discoveredSubs += HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url)
                    }
                    entries.filter { it.isAudio }.forEach {
                        discoveredAudio += HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url)
                    }
                    if (video != null) {
                        resolvedUrl = video.url
                    } else {
                        val srcMatch = DIRECT_VIDEO_URL_REGEX.find(html)?.value
                        if (srcMatch != null) {
                            val abs = if (srcMatch.startsWith("http", true)) srcMatch
                            else "${BdixNetworkFactory.originOf(finalUrl).orEmpty()}/${srcMatch.trimStart('/')}"
                            resolvedUrl = BdixNetworkFactory.normalizeMediaUrl(abs)
                        } else {
                            resolvedUrl = finalUrl
                            diagnosticNote = "Server returned HTML page instead of video file"
                        }
                    }
                } else {
                    resolvedUrl = finalUrl
                    diagnosticNote = "Server responded HTTP $code"
                }
            }
        }.onFailure { err ->
            diagnosticNote = err.message?.take(120)
        }

        // Step 3: Real-time parent directory scan on the BDIX HTTP/h5ai server for ALL extra subtitles & audio files
        val parentTracks = scanHttpParentDirectoryForTracks(resolvedUrl)
        discoveredSubs += parentTracks.first
        discoveredAudio += parentTracks.second

        ResolvedStream(
            playableUrl = resolvedUrl,
            subtitleTracks = discoveredSubs.distinctBy { it.url },
            audioTracks = discoveredAudio.distinctBy { it.url },
            diagnosticNote = diagnosticNote
        )
    }

    private fun resolveDirectLinkFromCirclePostUrl(postUrl: String): String? {
        return runCatching {
            val req = Request.Builder().url(postUrl).header("Accept", "application/json").get().build()
            baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 512 * 1024)
                val obj = json.parseToJsonElement(raw).jsonObject
                val apiBase = postUrl.substringBefore("/posts/")
                val content = obj["content"]
                when (content) {
                    is JsonPrimitive -> content.content.trim().takeIf { it.isNotBlank() }?.let { resolveCircleLink(apiBase, it) }
                    is JsonArray -> content.firstOrNull()?.jsonObject?.get("episodes")?.jsonArray
                        ?.firstOrNull()?.jsonObject?.get("link")?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() }?.let { resolveCircleLink(apiBase, it) }
                    else -> null
                }
            }
        }.getOrNull()
    }

    /**
     * Scans the parent directory of an HTTP/h5ai video stream URL (with a short 2.2s timeout)
     * to discover multiple external `.srt`/`.vtt`/`.ass` subtitles and `.mka`/`.ac3`/`.aac` audio tracks.
     */
    private fun scanHttpParentDirectoryForTracks(videoUrl: String): Pair<List<ExternalTrack>, List<ExternalTrack>> {
        val parentUrl = videoUrl.substringBeforeLast('/', "")
            .takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            ?.let { "$it/" } ?: return emptyList<ExternalTrack>() to emptyList()

        val fastClient = baseClient.newBuilder()
            .connectTimeout(2200, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .build()

        // Try standard HTML listing first (works on Apache/Nginx/CircleFTP index1/index2/FTPBD)
        val entries = runCatching {
            val req = Request.Builder().url(parentUrl).get().build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<DirectoryEntry>()
                val ct = resp.header("Content-Type").orEmpty()
                if (!ct.contains("html", true) && !ct.contains("text", true)) return@use emptyList()
                val html = BdixServerScanner.readCappedString(resp.body, 200 * 1024)
                HttpDirectoryParser.parseHtmlListing(html, resp.request.url.toString())
            }
        }.getOrDefault(emptyList()).ifEmpty {
            // Try h5ai POST fallback (DhakaFlix /DHAKA-FLIX-XX/ folders)
            runCatching {
                val pathOnly = URI(parentUrl).rawPath ?: "/"
                val h5aiRoot = computeH5aiApiRoot(parentUrl)
                val payload = """{"action":"get","items":{"href":"$pathOnly","what":1}}"""
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val req = Request.Builder().url(h5aiRoot).post(payload).build()
                fastClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) emptyList()
                    else HttpDirectoryParser.parseH5aiJson(BdixServerScanner.readCappedString(resp.body, 200 * 1024), parentUrl)
                }
            }.getOrDefault(emptyList())
        }

        val subs = entries.filter { it.isSubtitle }.map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }
        val audios = entries.filter { it.isAudio }.map { HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url) }
        return subs to audios
    }

    private fun scanFtpParentDirectoryForTracks(ftpUrl: String): Pair<List<ExternalTrack>, List<ExternalTrack>> {
        val uri = runCatching { URI(ftpUrl) }.getOrNull() ?: return emptyList<ExternalTrack>() to emptyList()
        val host = uri.host ?: return emptyList<ExternalTrack>() to emptyList()
        val port = if (uri.port > 0) uri.port else 21
        val userInfo = uri.rawUserInfo
        val user = userInfo?.substringBefore(":")?.let { URLDecoder.decode(it, "UTF-8") }?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = userInfo?.substringAfter(":", "")?.let { URLDecoder.decode(it, "UTF-8") } ?: "bdixstream@local"
        val remotePath = URLDecoder.decode(uri.rawPath ?: "/", "UTF-8")
        val parentPath = remotePath.substringBeforeLast('/', "/")

        val ftp = FTPClient()
        return try {
            ftp.connectTimeout = 2500
            ftp.defaultTimeout = 3000
            ftp.controlEncoding = "UTF-8"
            ftp.isRemoteVerificationEnabled = false
            ftp.connect(host, port)
            if (!ftp.login(user, pass)) return emptyList<ExternalTrack>() to emptyList()
            ftp.enterLocalPassiveMode()
            val files = ftp.listFiles(parentPath)
            val subs = mutableListOf<ExternalTrack>()
            val audios = mutableListOf<ExternalTrack>()
            for (f in files) {
                if (!f.isFile) continue
                val ext = f.name.substringAfterLast('.', "").lowercase()
                val fullPath = if (parentPath.endsWith("/")) "$parentPath${f.name}" else "$parentPath/${f.name}"
                val fileUrl = buildFtpUrl(host, port, fullPath, if (user == "anonymous") null else user, if (user == "anonymous") null else pass)
                if (ext in HttpDirectoryParser.SUBTITLE_EXTENSIONS) {
                    subs += HttpDirectoryParser.buildExternalSubtitleTrack(f.name, fileUrl)
                } else if (ext in HttpDirectoryParser.AUDIO_EXTENSIONS) {
                    audios += HttpDirectoryParser.buildExternalAudioTrack(f.name, fileUrl)
                }
            }
            subs to audios
        } catch (_: Exception) {
            emptyList<ExternalTrack>() to emptyList()
        } finally {
            runCatching { if (ftp.isConnected) ftp.disconnect() }
        }
    }

    /**
     * Real-time CircleFTP REST API (`http://new.circleftp.net:5000/api`) crawler:
     * Fetches live Movies (`type=singleVideo`) AND live TV Series (`type=series`),
     * strictly skips non-media posts (`singleFile`, `multiFile` games/software),
     * populates full real-time catalog immediately, and pre-loads direct stream details.
     */
    private suspend fun crawlCircleFtpApi(
        server: BdixServerEntity,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = apiBase.removeSuffix("/api") + "/uploads/"
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        onProgress(CrawlProgress(server.id, server.name, "Loading live CircleFTP Movies & TV Series...", 1, 0))

        val halfLimit = (maxItems / 2).coerceIn(40, 100)
        val rawPosts = mutableListOf<JsonObject>()
        val seenIds = mutableSetOf<String>()

        // Fetch dedicated real-time Movies (`singleVideo`) + TV Series (`series`) + latest combined fallback
        val endpoints = listOf(
            "$apiBase/posts?type=singleVideo&order=desc&limit=$halfLimit",
            "$apiBase/posts?type=series&order=desc&limit=$halfLimit",
            "$apiBase/posts?order=desc&limit=$halfLimit"
        )

        for (endpoint in endpoints) {
            currentCoroutineContext().ensureActive()
            runCatching {
                val req = Request.Builder().url(endpoint).header("Accept", "application/json").get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val raw = BdixServerScanner.readCappedString(resp.body, 2 * 1024 * 1024)
                    val posts = json.parseToJsonElement(raw).jsonObject["posts"]?.jsonArray ?: return@use
                    for (el in posts) {
                        val obj = el.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.content ?: continue
                        if (seenIds.add(id)) {
                            rawPosts += obj
                        }
                    }
                }
            }
        }

        val mediaItems = mutableListOf<MediaItemEntity>()
        val allEpisodes = mutableListOf<EpisodeEntity>()
        var lastEmit = 0L

        for ((index, summary) in rawPosts.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (mediaItems.size >= maxItems) break
            val baseItem = parseCircleFtpSummaryItem(server, apiBase, uploadsBase, summary) ?: continue

            // If content is already embedded, parse full stream/episodes right away;
            // otherwise eagerly resolve the first 16 posts so Home/Hero streams start instantaneously,
            // and keep remaining posts fast-loaded (detail resolves on-demand in ~50ms when tapped!).
            if (summary["content"] != null) {
                val detailRes = parseCircleFtpDetailIntoResult(server, apiBase, uploadsBase, baseItem, summary)
                if (detailRes != null) {
                    mediaItems += detailRes.updatedItem
                    allEpisodes += detailRes.episodes
                }
            } else if (mediaItems.size < 16 && baseItem.remotePostId != null) {
                val fetched = runCatching {
                    val dReq = Request.Builder().url("$apiBase/posts/${baseItem.remotePostId}").header("Accept", "application/json").get().build()
                    client.newCall(dReq).execute().use { dResp ->
                        if (!dResp.isSuccessful) null
                        else {
                            val dObj = json.parseToJsonElement(BdixServerScanner.readCappedString(dResp.body, 512 * 1024)).jsonObject
                            parseCircleFtpDetailIntoResult(server, apiBase, uploadsBase, baseItem, dObj)
                        }
                    }
                }.getOrNull()
                if (fetched != null) {
                    mediaItems += fetched.updatedItem
                    allEpisodes += fetched.episodes
                } else {
                    mediaItems += baseItem
                }
            } else {
                mediaItems += baseItem
            }

            val now = System.currentTimeMillis()
            if (now - lastEmit >= 350L) {
                lastEmit = now
                onProgress(CrawlProgress(server.id, server.name, baseItem.title, index + 1, mediaItems.size))
            }
        }

        onProgress(CrawlProgress(server.id, server.name, "Synced live CircleFTP catalog", rawPosts.size, mediaItems.size, isFinished = true))
        val dedupItems = mediaItems.distinctBy { it.id }
        return CrawlResult(
            items = dedupItems,
            episodes = allEpisodes.distinctBy { it.id },
            movieCount = dedupItems.count { it.mediaType == MediaType.MOVIE },
            seriesCount = dedupItems.count { it.mediaType == MediaType.TV_SERIES }
        )
    }

    /**
     * Parses a CircleFTP post list item (`singleVideo` -> MOVIE, `series` -> TV_SERIES).
     * Filters out games/software/archives (`singleFile`, `multiFile`).
     */
    private fun parseCircleFtpSummaryItem(
        server: BdixServerEntity,
        apiBase: String,
        uploadsBase: String,
        obj: JsonObject
    ): MediaItemEntity? {
        val postId = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
        val typeStr = obj["type"]?.jsonPrimitive?.content?.trim().orEmpty()

        val mediaType = when (typeStr.lowercase()) {
            "singlevideo", "movie" -> MediaType.MOVIE
            "series", "tv" -> MediaType.TV_SERIES
            "singlefile", "multifile", "software", "game" -> return null
            else -> {
                if (obj["content"] is JsonArray) MediaType.TV_SERIES else MediaType.MOVIE
            }
        }

        val rawTitle = obj["title"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: obj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: return null

        val yearStr = obj["year"]?.jsonPrimitive?.content.orEmpty()
        val year = Regex("""\d{4}""").find(yearStr)?.value?.toIntOrNull()
        val quality = obj["quality"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val imageRaw = obj["image"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: obj["imageSm"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val posterUrl = imageRaw?.let { img ->
            val full = if (img.startsWith("http", true)) img else "$uploadsBase${img.trimStart('/')}"
            BdixNetworkFactory.normalizeMediaUrl(full)
        }
        val overview = obj["metaData"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val categories = obj["categories"]?.jsonArray
            ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content?.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val rating = obj["imdbRating"]?.jsonPrimitive?.doubleOrNull
            ?: obj["rating"]?.jsonPrimitive?.doubleOrNull
        val parsed = MediaMetadataParser.parse(rawTitle, "${categories.joinToString("/")}/$rawTitle", rating)
        val genres = categories
            .filterNot { it.equals("movies", true) || it.equals("series", true) || it.equals("tv series", true) }
            .ifEmpty { parsed.genres }
            .distinct()
            .ifEmpty { listOf("Uncategorized") }

        val itemId = MediaMetadataParser.deterministicId(server.id, "circleftp", postId)
        val postApiUrl = "$apiBase/posts/$postId"

        return MediaItemEntity(
            id = itemId,
            serverId = server.id,
            serverName = server.name,
            title = parsed.cleanTitle.ifBlank { rawTitle },
            originalFileName = rawTitle,
            mediaType = mediaType,
            streamUrl = postApiUrl, // Resolved live via /api/posts/{id} if not already replaced by direct video link
            folderUrl = postApiUrl,
            remotePostId = postId,
            posterUrl = posterUrl,
            language = parsed.language,
            genres = genres.joinToString(", "),
            primaryGenre = genres.first(),
            releaseYear = year ?: parsed.releaseYear,
            imdbRating = rating ?: parsed.imdbRating,
            imdbId = parsed.imdbId,
            overview = overview,
            quality = quality ?: parsed.quality
        )
    }

    private fun parseCircleFtpDetailIntoResult(
        server: BdixServerEntity,
        apiBase: String,
        uploadsBase: String,
        baseItem: MediaItemEntity,
        postObj: JsonObject
    ): PostDetailResult? {
        val rawTitle = postObj["title"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: postObj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: baseItem.originalFileName
        val quality = postObj["quality"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: baseItem.quality
        val overview = postObj["metaData"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: baseItem.overview
        val imageRaw = postObj["image"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: postObj["imageSm"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val posterUrl = imageRaw?.let { img ->
            val full = if (img.startsWith("http", true)) img else "$uploadsBase${img.trimStart('/')}"
            BdixNetworkFactory.normalizeMediaUrl(full)
        } ?: baseItem.posterUrl
        val categories = postObj["categories"]?.jsonArray
            ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content?.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val parsed = MediaMetadataParser.parse(rawTitle, "${categories.joinToString("/")}/$rawTitle", baseItem.imdbRating)
        val genres = categories
            .filterNot { it.equals("movies", true) || it.equals("series", true) || it.equals("tv series", true) }
            .ifEmpty { baseItem.genreList() }
            .distinct()
            .ifEmpty { listOf("Uncategorized") }

        val content = postObj["content"]
        if (content is JsonArray) {
            val episodes = mutableListOf<EpisodeEntity>()
            content.forEachIndexed { sIdx, sEl ->
                val sObj = sEl.jsonObject
                val seasonName = sObj["seasonName"]?.jsonPrimitive?.content.orEmpty()
                val seasonNum = Regex("""(?i)(?:season|s)\s*(\d{1,2})""").find(seasonName)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: (sIdx + 1)
                val epArr = sObj["episodes"]?.jsonArray ?: return@forEachIndexed
                epArr.forEachIndexed { eIdx, eEl ->
                    val epObj = eEl.jsonObject
                    val link = epObj["link"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                    val normalizedLink = resolveCircleLink(apiBase, link)
                    val epTitleRaw = epObj["title"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                        ?: "Episode ${eIdx + 1}"
                    val parsedEp = MediaMetadataParser.parse(epTitleRaw, normalizedLink)
                    val epNum = parsedEp.episodeNumber ?: (eIdx + 1)
                    episodes += EpisodeEntity(
                        id = MediaMetadataParser.deterministicId(baseItem.id, "s$seasonNum", "e$epNum", normalizedLink),
                        mediaItemId = baseItem.id,
                        serverId = server.id,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        title = epTitleRaw,
                        streamUrl = normalizedLink,
                        fileName = runCatching { URLDecoder.decode(normalizedLink.substringAfterLast('/'), "UTF-8") }.getOrDefault(epTitleRaw),
                        quality = parsedEp.quality ?: quality
                    )
                }
            }
            if (episodes.isEmpty()) return null
            val sortedEps = episodes.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            val updated = baseItem.copy(
                mediaType = MediaType.TV_SERIES,
                streamUrl = sortedEps.first().streamUrl,
                posterUrl = posterUrl,
                overview = overview,
                quality = quality,
                language = if (baseItem.language == "Unknown") parsed.language else baseItem.language,
                genres = genres.joinToString(", "),
                primaryGenre = genres.first(),
                seasonCount = sortedEps.map { it.seasonNumber }.distinct().size,
                episodeCount = sortedEps.size
            )
            return PostDetailResult(updated, sortedEps)
        } else if (content is JsonPrimitive) {
            val link = content.content.trim()
            if (link.isBlank()) return null
            val normalizedLink = resolveCircleLink(apiBase, link)
            val decodedFile = runCatching { URLDecoder.decode(normalizedLink.substringAfterLast('/'), "UTF-8") }.getOrDefault(rawTitle)
            val updated = baseItem.copy(
                mediaType = MediaType.MOVIE,
                streamUrl = normalizedLink,
                originalFileName = decodedFile,
                posterUrl = posterUrl,
                overview = overview,
                quality = quality ?: MediaMetadataParser.parse(decodedFile, normalizedLink).quality,
                language = if (baseItem.language == "Unknown") parsed.language else baseItem.language,
                genres = genres.joinToString(", "),
                primaryGenre = genres.first()
            )
            return PostDetailResult(updated, emptyList())
        }
        return null
    }

    private fun resolveCircleLink(apiBase: String, rawLink: String): String {
        val resolved = when {
            rawLink.startsWith("http://", true) || rawLink.startsWith("https://", true) -> rawLink
            rawLink.startsWith("//") -> "http:$rawLink"
            rawLink.startsWith("/") -> "${BdixNetworkFactory.originOf(apiBase).orEmpty()}$rawLink"
            else -> "${apiBase.removeSuffix("/api")}/$rawLink"
        }
        return BdixNetworkFactory.normalizeMediaUrl(resolved)
    }

    private suspend fun crawlHttpIndex(
        server: BdixServerEntity,
        maxDepth: Int,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        val startUrl = BdixNetworkFactory.normalizeMediaUrl(
            if (server.baseUrl.endsWith("/")) server.baseUrl else "${server.baseUrl}/"
        )
        val shareApiRoot = computeH5aiApiRoot(startUrl)
        queue.add(startUrl to 0)
        visited.add(startUrl)

        val discoveredVideos = mutableListOf<DiscoveredVideo>()
        var dirsScanned = 0
        val maxDirsToVisit = 110
        var lastEmit = 0L

        while (queue.isNotEmpty() && dirsScanned < maxDirsToVisit && discoveredVideos.size < maxItems) {
            currentCoroutineContext().ensureActive()
            val (dirUrl, depth) = queue.removeFirst()
            dirsScanned++

            val now = System.currentTimeMillis()
            if (now - lastEmit >= 400L) {
                lastEmit = now
                onProgress(
                    CrawlProgress(
                        serverId = server.id,
                        serverName = server.name,
                        currentDirectory = dirUrl.removePrefix(server.baseUrl).ifBlank { "/" },
                        directoriesScanned = dirsScanned,
                        videosFound = discoveredVideos.size
                    )
                )
            }

            val entries = fetchHttpDirectoryEntries(client, server, dirUrl, shareApiRoot)
            if (entries.isEmpty()) continue

            val subtitles = entries.filter { it.isSubtitle }
                .map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }
            val audios = entries.filter { it.isAudio }
                .map { HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url) }

            val folderPoster = entries.firstOrNull {
                it.isImage && (
                    it.name.contains("poster", ignoreCase = true) ||
                        it.name.contains("folder", ignoreCase = true) ||
                        it.name.contains("cover", ignoreCase = true)
                    )
            }?.url ?: entries.firstOrNull { it.isImage }?.url

            for (video in entries.filter { it.isVideo }) {
                if (discoveredVideos.size >= maxItems) break
                val videoStem = video.name.substringBeforeLast('.').lowercase()
                val matchingSubs = subtitles.filter { it.url.lowercase().contains(videoStem) }.ifEmpty { subtitles }
                val matchingAudios = audios.filter { it.url.lowercase().contains(videoStem) }.ifEmpty { audios }

                discoveredVideos += DiscoveredVideo(
                    fileName = video.name,
                    streamUrl = BdixNetworkFactory.normalizeMediaUrl(video.url),
                    folderUrl = dirUrl,
                    subtitleTracks = matchingSubs,
                    audioTracks = matchingAudios,
                    posterUrl = (video.inlinePosterUrl ?: folderPoster)?.let { BdixNetworkFactory.normalizeMediaUrl(it) },
                    sizeBytes = video.sizeBytes,
                    inlineImdbRating = video.inlineImdbRating
                )
            }

            if (depth < maxDepth) {
                val subDirs = entries
                    .filter { it.isDirectory && visited.add(it.url) }
                    .sortedByDescending { directoryPriorityScore(it.name) }
                    .take(28)
                for (sub in subDirs) {
                    queue.addLast(sub.url to (depth + 1))
                }
            }
        }

        val result = buildCatalogFromVideos(server, discoveredVideos)
        onProgress(CrawlProgress(server.id, server.name, "Done", dirsScanned, result.items.size, isFinished = true))
        return result
    }

    private fun computeH5aiApiRoot(startUrl: String): String {
        val uri = runCatching { URI(startUrl) }.getOrNull() ?: return startUrl
        val origin = "${uri.scheme}://${uri.authority}"
        val firstSeg = uri.rawPath?.split("/")?.firstOrNull { it.isNotBlank() }
        return if (firstSeg != null) "$origin/$firstSeg/" else "$origin/"
    }

    private fun fetchHttpDirectoryEntries(
        client: OkHttpClient,
        server: BdixServerEntity,
        dirUrl: String,
        h5aiApiRoot: String
    ): List<DirectoryEntry> {
        if (server.protocol == ServerProtocol.H5AI_INDEX) {
            val pathOnly = runCatching { URI(dirUrl).rawPath }.getOrNull()?.ifBlank { "/" } ?: "/"
            val payload = """{"action":"get","items":{"href":"$pathOnly","what":1}}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            for (endpoint in listOf(h5aiApiRoot, dirUrl).distinct()) {
                val h5aiEntries = runCatching {
                    val req = Request.Builder().url(endpoint).header("Content-Type", "application/json").post(payload).build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            HttpDirectoryParser.parseH5aiJson(BdixServerScanner.readCappedString(resp.body, 512 * 1024), dirUrl)
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
                if (h5aiEntries.isNotEmpty()) return h5aiEntries
            }
        }

        return runCatching {
            val req = Request.Builder().url(dirUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val contentType = resp.header("Content-Type").orEmpty()
                if (!contentType.contains("html", ignoreCase = true) &&
                    !contentType.contains("text", ignoreCase = true) &&
                    contentType.isNotBlank()
                ) return emptyList()
                HttpDirectoryParser.parseHtmlListing(BdixServerScanner.readCappedString(resp.body, 512 * 1024), resp.request.url.toString())
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun crawlNativeFtp(
        server: BdixServerEntity,
        maxDepth: Int,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val uri = URI(BdixNetworkFactory.normalizeMediaUrl(server.baseUrl.trim()))
        val host = uri.host ?: return CrawlResult(emptyList(), emptyList(), 0, 0)
        val port = if (uri.port > 0) uri.port else 21
        val user = server.username?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = server.password ?: "bdixstream@local"
        val startPath = uri.path?.takeIf { it.isNotBlank() } ?: "/"

        val ftp = FTPClient()
        val discovered = mutableListOf<DiscoveredVideo>()
        var dirsScanned = 0
        var lastEmit = 0L

        try {
            ftp.connectTimeout = 6000
            ftp.defaultTimeout = 8000
            ftp.controlEncoding = "UTF-8"
            ftp.isRemoteVerificationEnabled = false
            ftp.connect(host, port)
            if (!ftp.login(user, pass)) throw IllegalStateException("FTP login failed (${ftp.replyCode})")
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)

            val visited = mutableSetOf(startPath)
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.add(startPath to 0)

            while (queue.isNotEmpty() && dirsScanned < 100 && discovered.size < maxItems) {
                currentCoroutineContext().ensureActive()
                val (path, depth) = queue.removeFirst()
                dirsScanned++

                val now = System.currentTimeMillis()
                if (now - lastEmit >= 400L) {
                    lastEmit = now
                    onProgress(CrawlProgress(server.id, server.name, path, dirsScanned, discovered.size))
                }

                val files = runCatching { ftp.listFiles(path) }.getOrDefault(emptyArray())
                val subtitles = files.filter { f ->
                    f.isFile && f.name.substringAfterLast('.', "").lowercase() in HttpDirectoryParser.SUBTITLE_EXTENSIONS
                }.map { f ->
                    val p = if (path.endsWith("/")) "$path${f.name}" else "$path/${f.name}"
                    HttpDirectoryParser.buildExternalSubtitleTrack(f.name, buildFtpUrl(host, port, p, server.username, server.password))
                }
                val audios = files.filter { f ->
                    f.isFile && f.name.substringAfterLast('.', "").lowercase() in HttpDirectoryParser.AUDIO_EXTENSIONS
                }.map { f ->
                    val p = if (path.endsWith("/")) "$path${f.name}" else "$path/${f.name}"
                    HttpDirectoryParser.buildExternalAudioTrack(f.name, buildFtpUrl(host, port, p, server.username, server.password))
                }

                for (file in files) {
                    if (file.name == "." || file.name == "..") continue
                    val fullPath = if (path.endsWith("/")) "$path${file.name}" else "$path/${file.name}"
                    if (file.isFile) {
                        val ext = file.name.substringAfterLast('.', "").lowercase()
                        if (ext in HttpDirectoryParser.VIDEO_EXTENSIONS && discovered.size < maxItems) {
                            discovered += DiscoveredVideo(
                                fileName = file.name,
                                streamUrl = buildFtpUrl(host, port, fullPath, server.username, server.password),
                                folderUrl = buildFtpUrl(host, port, path, server.username, server.password),
                                subtitleTracks = subtitles,
                                audioTracks = audios,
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
        onProgress(CrawlProgress(server.id, server.name, "Done", dirsScanned, result.items.size, isFinished = true))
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
        val authHeader = """MediaBrowser Client="BDIXStream", Device="Android", DeviceId="bdixstream-android", Version="1.2.0""""

        var token = server.apiToken
        var userId = server.embyUserId

        if (token.isNullOrBlank() || userId.isNullOrBlank()) {
            val authInfo = authenticateEmby(client, cleanBase, authHeader, server.username, server.password)
            token = authInfo?.first
            userId = authInfo?.second
        }

        if (userId.isNullOrBlank()) {
            onProgress(CrawlProgress(server.id, server.name, "Login required", 1, 0, isFinished = true, errorMessage = "Provide Emby username & password"))
            return CrawlResult(emptyList(), emptyList(), 0, 0)
        }

        onProgress(CrawlProgress(server.id, server.name, "Fetching Emby/Jellyfin library...", 1, 0))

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
            val raw = BdixServerScanner.readCappedString(resp.body, 3 * 1024 * 1024)
            val root = json.parseToJsonElement(raw).jsonObject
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
                val runtimeMins = obj["RunTimeTicks"]?.jsonPrimitive?.longOrNull?.let { (it / 600_000_000L).toInt() }

                val parsedHints = MediaMetadataParser.parse(name, path, rating)
                val tokenQuery = if (!token.isNullOrBlank()) "&api_key=$token" else ""
                val posterUrl = "$cleanBase/Items/$embyId/Images/Primary?maxWidth=340$tokenQuery"
                val backdropUrl = "$cleanBase/Items/$embyId/Images/Backdrop?maxWidth=720$tokenQuery"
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

        onProgress(CrawlProgress(server.id, server.name, "Done", 1, mediaItems.size, isFinished = true))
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
        if (!username.isNullOrBlank()) {
            val payload = """{"Username":"$username","Pw":"${password.orEmpty()}"}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val res = runCatching {
                val req = Request.Builder().url("$cleanBase/Users/AuthenticateByName").header("X-Emby-Authorization", authHeader).post(payload).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val obj = json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 64 * 1024)).jsonObject
                    val tok = obj["AccessToken"]?.jsonPrimitive?.content ?: return null
                    val uid = obj["User"]?.jsonObject?.get("Id")?.jsonPrimitive?.content ?: return null
                    tok to uid
                }
            }.getOrNull()
            if (res != null) return res
        }

        return runCatching {
            val req = Request.Builder().url("$cleanBase/Users/Public").header("X-Emby-Authorization", authHeader).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val users = json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 64 * 1024)).jsonArray
                val guest = users.firstOrNull { it.jsonObject["HasPassword"]?.jsonPrimitive?.content == "false" }?.jsonObject
                    ?: users.firstOrNull()?.jsonObject ?: return null
                val guestName = guest["Name"]?.jsonPrimitive?.content ?: return null
                val payload = """{"Username":"$guestName","Pw":""}"""
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val loginReq = Request.Builder().url("$cleanBase/Users/AuthenticateByName").header("X-Emby-Authorization", authHeader).post(payload).build()
                client.newCall(loginReq).execute().use { loginResp ->
                    if (!loginResp.isSuccessful) return null
                    val obj = json.parseToJsonElement(BdixServerScanner.readCappedString(loginResp.body, 64 * 1024)).jsonObject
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
            val url = "$cleanBase/Shows/$seriesEmbyId/Episodes?UserId=$userId&Fields=Path&Limit=150"
            val req = Request.Builder()
                .url(url)
                .header("X-Emby-Authorization", authHeader)
                .apply { if (!token.isNullOrBlank()) header("X-Emby-Token", token) }
                .get()
                .build()
            val tokenQuery = if (!token.isNullOrBlank()) "&api_key=$token" else ""
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 512 * 1024))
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
            val parsed = MediaMetadataParser.parse(video.fileName, video.streamUrl, video.inlineImdbRating)
            if (parsed.mediaType == MediaType.TV_SERIES) {
                seriesBuckets.getOrPut(parsed.cleanTitle.lowercase().trim()) { mutableListOf() }.add(video to parsed)
            } else {
                val id = MediaMetadataParser.deterministicId(server.id, "movie", parsed.cleanTitle, parsed.releaseYear?.toString().orEmpty(), video.streamUrl)
                movies += MediaItemEntity(
                    id = id,
                    serverId = server.id,
                    serverName = server.name,
                    title = parsed.cleanTitle,
                    originalFileName = video.fileName,
                    mediaType = MediaType.MOVIE,
                    streamUrl = video.streamUrl,
                    folderUrl = video.folderUrl,
                    subtitleUrl = video.subtitleTracks.firstOrNull()?.url,
                    subtitleTracksJson = json.encodeToString(video.subtitleTracks),
                    audioTracksJson = json.encodeToString(video.audioTracks),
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
                        subtitleUrl = vid.subtitleTracks.firstOrNull()?.url,
                        subtitleTracksJson = json.encodeToString(vid.subtitleTracks),
                        audioTracksJson = json.encodeToString(vid.audioTracks),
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
                subtitleTracksJson = sortedEps.firstOrNull()?.subtitleTracksJson ?: "[]",
                audioTracksJson = sortedEps.firstOrNull()?.audioTracksJson ?: "[]",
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
        val subtitleTracks: List<ExternalTrack>,
        val audioTracks: List<ExternalTrack>,
        val posterUrl: String?,
        val sizeBytes: Long?,
        val inlineImdbRating: Double?
    )

    companion object {
        private val DIRECT_VIDEO_URL_REGEX = Regex(
            """(?:https?://[^\s"'<>]+|/[^\s"'<>]+)\.(?:mp4|mkv|m3u8|webm|avi|mov)(?:\?[^\s"'<>]*)?""",
            RegexOption.IGNORE_CASE
        )
    }
}
