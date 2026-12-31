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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
    val fallbackUrl: String? = null,
    val subtitleTracks: List<ExternalTrack> = emptyList(),
    val audioTracks: List<ExternalTrack> = emptyList(),
    val diagnosticNote: String? = null
)

data class PostDetailResult(
    val updatedItem: MediaItemEntity,
    val episodes: List<EpisodeEntity>
)

data class CircleFtpBatchResult(
    val items: List<MediaItemEntity>,
    val hasMorePages: Boolean,
    val totalReported: Int
)

/**
 * Real-time BDIX FTP & Media Crawler + Complete CircleFTP API Client + Multi-Audio/Subtitle FTP Scanner:
 * - CircleFTP (`http://new.circleftp.net/` -> `:5000/api` with `15.1.1.50:5000` direct IP failover):
 *   - Home page feed (`/api/home-page/getHomePagePosts`) + dynamic category discovery (`/api/categories`)
 *   - All Movie & TV Series categories (`categoryExact=<id>&page=<p>&order=desc&limit=30`) + infinite pagination
 *   - Live API search (`?searchTerm=...&order=desc&limit=40`)
 *   - On-demand real-time post detail (`/api/posts/{id}`) resolving exact stream URLs, seasons, and episodes
 *   - Automatic domain -> direct IP stream failover (`ftp3..ftp17`/`index1..2` -> `15.1.x.x`)
 * - DhakaFlix h5ai shares, CircleFTP index1/index2, Apache/Nginx autoindex, Emby/Jellyfin, and native `ftp://`
 * - Multi-subtitle (`.srt`, `.vtt`, `.ass`, `.ssa`) & multi-audio (`.mka`, `.ac3`, `.aac`, `.mp3`, `.flac`) FTP folder discovery
 */
class BdixMediaCrawler(
    private val baseClient: OkHttpClient,
    private val streamingClient: OkHttpClient = baseClient
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Volatile
    private var cachedDirectLinkItems: List<MediaItemEntity> = emptyList()

    suspend fun crawlServer(
        server: BdixServerEntity,
        maxDepth: Int = 4,
        maxItems: Int = 50_000,
        onProgress: (CrawlProgress) -> Unit = {}
    ): CrawlResult = withContext(Dispatchers.IO) {
        when (server.protocol) {
            ServerProtocol.CIRCLEFTP_API -> crawlCircleFtpComplete(server, maxItems.coerceAtLeast(50_000), onProgress)
            ServerProtocol.EMBY_JELLYFIN -> crawlEmbyJellyfin(server, maxItems, onProgress)
            ServerProtocol.FTP_NATIVE -> crawlNativeFtp(server, maxDepth, maxItems, onProgress)
            else -> crawlHttpIndex(server, maxDepth.coerceAtLeast(4), maxItems, onProgress)
        }
    }

    /**
     * Fetches a JSON response from a CircleFTP API endpoint, transparently falling back to
     * `http://15.1.1.50:5000/api/...` if `new.circleftp.net` fails DNS or network resolution.
     */
    private fun fetchCircleJson(
        client: OkHttpClient,
        url: String,
        maxBytes: Int = 2 * 1024 * 1024
    ): String? {
        val candidates = listOfNotNull(url, CircleFtpApi.alternateApiUrl(url)).distinct()
        for (candidate in candidates) {
            val body = runCatching {
                val req = Request.Builder()
                    .url(candidate)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else BdixServerScanner.readCappedString(resp.body, maxBytes)
                }
            }.getOrNull()
            if (!body.isNullOrBlank()) return body
        }
        return null
    }

    /**
     * Real-time CircleFTP live search (`GET /api/posts?searchTerm=<q>&order=desc&page=<p>&limit=40`)
     * so users can find and play ANY movie or TV series hosted on http://new.circleftp.net/.
     */
    suspend fun searchCircleFtpLive(
        server: BdixServerEntity,
        query: String,
        page: Int = 1
    ): List<MediaItemEntity> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext emptyList()
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = CircleFtpApi.uploadsBaseFromApi(apiBase)
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val url = "$apiBase/posts?searchTerm=$encoded&order=desc&page=$page&limit=40"

        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        val raw = fetchCircleJson(client, url, 2 * 1024 * 1024) ?: return@withContext emptyList()
        val parsedPage = CircleFtpApi.parsePostsPage(raw)
        parsedPage.posts.mapNotNull { obj ->
            runCatching {
                CircleFtpApi.parseSummaryPost(server, apiBase, uploadsBase, obj)
            }.getOrNull()
        }.distinctBy { it.id }
    }

    /**
     * Fetches a live paginated batch of CircleFTP Movies, TV Series, or TV Shows across categories for infinite scrolling.
     */
    suspend fun fetchCircleFtpPageBatch(
        server: BdixServerEntity,
        mediaType: MediaType,
        page: Int,
        limitPerCategory: Int = 25
    ): CircleFtpBatchResult = withContext(Dispatchers.IO) {
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = CircleFtpApi.uploadsBaseFromApi(apiBase)
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        val categories = when (mediaType) {
            MediaType.MOVIE -> CircleFtpApi.DEFAULT_MOVIE_CATEGORIES.filter { it.id != 80 }
            MediaType.TV_SERIES -> CircleFtpApi.DEFAULT_SERIES_CATEGORIES
            MediaType.TV_SHOW -> CircleFtpApi.DEFAULT_TV_SHOW_CATEGORIES
        }

        val sem = Semaphore(12)
        val results = coroutineScope {
            categories.map { cat ->
                async {
                    sem.withPermit {
                        val url = "$apiBase/posts?categoryExact=${cat.id}&page=$page&order=desc&limit=$limitPerCategory"
                        val raw = fetchCircleJson(client, url, 2 * 1024 * 1024) ?: return@withPermit Triple(emptyList<MediaItemEntity>(), false, 0)
                        val pageResp = CircleFtpApi.parsePostsPage(raw)
                        val items = pageResp.posts.mapNotNull { obj ->
                            runCatching {
                                CircleFtpApi.parseSummaryPost(server, apiBase, uploadsBase, obj, cat)
                            }.getOrNull()
                        }
                        val hasNext = pageResp.activePage < pageResp.totalPages && pageResp.posts.isNotEmpty()
                        Triple(items, hasNext, pageResp.totalItems)
                    }
                }
            }.awaitAll()
        }

        // Also pull general latest page as safety net so no uncategorized titles are missed
        val generalItems = if (page <= 8) {
            val generalRaw = fetchCircleJson(client, "$apiBase/posts?order=desc&page=$page&limit=50", 2 * 1024 * 1024)
            if (generalRaw != null) {
                CircleFtpApi.parsePostsPage(generalRaw).posts.mapNotNull { obj ->
                    runCatching { CircleFtpApi.parseSummaryPost(server, apiBase, uploadsBase, obj) }.getOrNull()
                }
            } else emptyList()
        } else emptyList()

        val allItems = (results.flatMap { it.first } + generalItems).distinctBy { it.id }
        val hasMore = results.any { it.second }
        val total = results.sumOf { it.third }
        CircleFtpBatchResult(allItems, hasMore, total)
    }

    /**
     * Real-time CircleFTP post detail fetch (`GET /api/posts/{id}` OR live search lookup for preloaded titles):
     * Loads fresh direct stream links for Movies OR complete Season/Episode lists for TV Series & TV Shows
     * straight from `http://new.circleftp.net/`.
     */
    suspend fun fetchCircleFtpPostDetail(
        server: BdixServerEntity,
        item: MediaItemEntity
    ): PostDetailResult? = withContext(Dispatchers.IO) {
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = CircleFtpApi.uploadsBaseFromApi(apiBase)
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        var postId = item.remotePostId
            ?: item.folderUrl.substringAfter("/posts/", "").substringBefore("?").takeIf { it.isNotBlank() }

        // If this is a preloaded title (no remotePostId yet), look up its exact live post on http://new.circleftp.net/!
        if (postId == null) {
            postId = findLiveCirclePostId(client, apiBase, item.title, item.releaseYear, item.mediaType)
                ?: return@withContext null
        }

        val raw = fetchCircleJson(client, "$apiBase/posts/$postId", 1024 * 1024) ?: return@withContext null
        runCatching {
            val postObj = with(CircleFtpApi) { json.parseToJsonElement(raw).asObj() } ?: return@runCatching null
            CircleFtpApi.parsePostDetail(server, apiBase, uploadsBase, item.copy(remotePostId = postId), postObj)
        }.getOrNull()
    }

    private fun findLiveCirclePostId(
        client: OkHttpClient,
        apiBase: String,
        title: String,
        year: Int?,
        mediaType: MediaType
    ): String? {
        val searchCandidates = buildList {
            add(title.trim())
            val beforeColon = title.substringBefore(":").trim()
            if (beforeColon.length >= 3 && !beforeColon.equals(title.trim(), true)) add(beforeColon)
            val beforeDash = title.substringBefore(" - ").trim()
            if (beforeDash.length >= 3 && !beforeDash.equals(title.trim(), true)) add(beforeDash)
            val noThe = title.trim().removePrefix("The ").removePrefix("the ").trim()
            if (noThe.length >= 3 && !noThe.equals(title.trim(), true)) add(noThe)
        }.distinct()

        for (q in searchCandidates) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val raw = fetchCircleJson(client, "$apiBase/posts?searchTerm=$encoded&order=desc&limit=25", 1536 * 1024)
                ?: continue
            val posts = CircleFtpApi.parsePostsPage(raw).posts
            if (posts.isEmpty()) continue
            val best = CircleFtpApi.findBestMatchingPost(posts, title, year, mediaType) ?: continue
            val id = with(CircleFtpApi) { best.str("id", "_id") }
            if (!id.isNullOrBlank()) return id
        }
        return null
    }

    /**
     * Resolves a stream URL in real time right before Media3 ExoPlayer plays it:
     * 1. If the URL is a preloaded `circleftp://resolve?...` link or CircleFTP `/api/posts/{id}` link,
     *    resolves the live direct video URL straight from `http://new.circleftp.net:5000/api`!
     * 2. Normalizes spaces/brackets (`[1080p]`) without double-encoding.
     * 3. Computes CircleFTP Direct IP fallback (`ftpX/indexX.circleftp.net` -> `15.1.x.x`) and verifies
     *    stream reachability via a fast `Range: bytes=0-1` probe, auto-failing over to Direct IP if DNS/HTTP fails.
     * 4. Inspects the video's parent FTP/HTTP directory in real time to discover ALL available
     *    multiple subtitle files (`.srt`, `.vtt`, `.ass`, `.ssa`) and external audio files
     *    (`.mka`, `.ac3`, `.aac`, `.mp3`, `.flac`) hosted alongside the video!
     */
    suspend fun resolvePlayableStream(
        rawUrl: String,
        existingSubtitles: List<ExternalTrack> = emptyList(),
        existingAudioTracks: List<ExternalTrack> = emptyList()
    ): ResolvedStream = withContext(Dispatchers.IO) {
        var candidateUrl = rawUrl.trim()

        // Step 1A: Preloaded title resolver (`circleftp://resolve?q=...`) -> search live CircleFTP & resolve stream!
        if (CircleFtpApi.isCircleResolveUrl(candidateUrl)) {
            val query = CircleFtpApi.parseCircleResolveUrl(candidateUrl)
            if (query != null) {
                val client = baseClient.newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(9, TimeUnit.SECONDS)
                    .build()
                val postId = findLiveCirclePostId(
                    client = client,
                    apiBase = BdixServerRegistry.CIRCLEFTP_API_URL,
                    title = query.title,
                    year = query.year,
                    mediaType = query.mediaType
                )
                if (postId != null) {
                    candidateUrl = "${BdixServerRegistry.CIRCLEFTP_API_URL}/posts/$postId"
                } else {
                    return@withContext ResolvedStream(
                        playableUrl = candidateUrl,
                        subtitleTracks = existingSubtitles,
                        audioTracks = existingAudioTracks,
                        diagnosticNote = "\"${query.title}\" was not found on CircleFTP right now. Try searching live on CircleFTP or ensure you are on BDIX Wi-Fi."
                    )
                }
            }
        }

        candidateUrl = BdixNetworkFactory.normalizeMediaUrl(candidateUrl)

        // Step 1B: If this is a CircleFTP post API link (not yet resolved to direct video link), resolve it live!
        if (candidateUrl.contains("/api/posts/", ignoreCase = true)) {
            val liveDirect = resolveDirectLinkFromCirclePostUrl(candidateUrl)
            if (liveDirect != null) {
                candidateUrl = liveDirect
            } else {
                return@withContext ResolvedStream(
                    playableUrl = candidateUrl,
                    subtitleTracks = existingSubtitles,
                    audioTracks = existingAudioTracks,
                    diagnosticNote = "Could not fetch direct video link from CircleFTP post API ($candidateUrl)"
                )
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
            return@withContext ResolvedStream(candidateUrl, null, existingSubtitles, existingAudioTracks)
        }

        val ipFallback = CircleFtpApi.toDirectIpUrl(candidateUrl)?.let { BdixNetworkFactory.normalizeMediaUrl(it) }
        var resolvedUrl = candidateUrl
        var alternateUrl: String? = ipFallback?.takeIf { it != candidateUrl }
        var diagnosticNote: String? = null
        val discoveredSubs = existingSubtitles.toMutableList()
        val discoveredAudio = existingAudioTracks.toMutableList()

        // Step 2: Fast Range 0-1 pre-flight check + redirect follow + Direct IP failover + HTML directory unwrap
        val probeClient = streamingClient.newBuilder()
            .connectTimeout(4500, TimeUnit.MILLISECONDS)
            .readTimeout(5500, TimeUnit.MILLISECONDS)
            .build()

        val primaryProbe = probeMediaUrl(probeClient, candidateUrl, discoveredSubs, discoveredAudio)
        if (primaryProbe.verifiedPlayable) {
            resolvedUrl = primaryProbe.resolvedUrl
        } else if (ipFallback != null && ipFallback != candidateUrl) {
            val fallbackProbe = probeMediaUrl(probeClient, ipFallback, discoveredSubs, discoveredAudio)
            if (fallbackProbe.verifiedPlayable) {
                resolvedUrl = fallbackProbe.resolvedUrl
                alternateUrl = candidateUrl
            } else {
                // Keep primary normalized URL + Direct IP fallback so ExoPlayer can still attempt both directly
                resolvedUrl = primaryProbe.resolvedUrl
                diagnosticNote = primaryProbe.note ?: fallbackProbe.note
            }
        } else {
            resolvedUrl = primaryProbe.resolvedUrl
            diagnosticNote = primaryProbe.note
        }

        // Step 3: Real-time parent directory scan on the BDIX HTTP/h5ai server for ALL extra subtitles & audio files
        val parentTracks = scanHttpParentDirectoryForTracks(resolvedUrl)
        discoveredSubs += parentTracks.first
        discoveredAudio += parentTracks.second

        ResolvedStream(
            playableUrl = resolvedUrl,
            fallbackUrl = alternateUrl,
            subtitleTracks = discoveredSubs.distinctBy { it.url },
            audioTracks = discoveredAudio.distinctBy { it.url },
            diagnosticNote = diagnosticNote
        )
    }

    private data class StreamProbeOutcome(
        val resolvedUrl: String,
        val verifiedPlayable: Boolean,
        val note: String? = null
    )

    private fun probeMediaUrl(
        client: OkHttpClient,
        url: String,
        discoveredSubs: MutableList<ExternalTrack>,
        discoveredAudio: MutableList<ExternalTrack>,
        folderDepth: Int = 0
    ): StreamProbeOutcome {
        return try {
            val req = Request.Builder()
                .url(url)
                .apply {
                    if (!url.endsWith("/")) header("Range", "bytes=0-1")
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = BdixNetworkFactory.normalizeMediaUrl(resp.request.url.toString())
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val code = resp.code

                when {
                    code in 200..299 && !contentType.contains("text/html") ->
                        StreamProbeOutcome(finalUrl, verifiedPlayable = true)

                    code in 200..299 && contentType.contains("text/html") -> {
                        val html = BdixServerScanner.readCappedString(resp.body, 4 * 1024 * 1024)
                        val entries = HttpDirectoryParser.parseHtmlListing(html, finalUrl)
                        entries.filter { it.isSubtitle }.forEach {
                            discoveredSubs += HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url)
                        }
                        entries.filter { it.isAudio }.forEach {
                            discoveredAudio += HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url)
                        }
                        val videos = entries.filter { it.isVideo }
                        val mainVideo = videos
                            .filterNot { it.name.contains("sample", ignoreCase = true) }
                            .maxByOrNull { it.sizeBytes ?: 0L }
                            ?: videos.firstOrNull()
                        if (mainVideo != null) {
                            StreamProbeOutcome(mainVideo.url, verifiedPlayable = true)
                        } else if (folderDepth < 2) {
                            // Unwrap Season / nested folder inside Direct Link title directory
                            val subDirs = entries.filter { it.isDirectory && !CircleFtpDirectLinks.isExcludedGamesOrSoftware(it.name) }
                                .sortedBy { it.name.lowercase() }
                            for (sub in subDirs.take(3)) {
                                val nested = probeMediaUrl(client, sub.url, discoveredSubs, discoveredAudio, folderDepth + 1)
                                if (nested.verifiedPlayable) return nested
                            }
                            val srcMatch = DIRECT_VIDEO_URL_REGEX.find(html)?.value
                            if (srcMatch != null) {
                                val abs = if (srcMatch.startsWith("http", true)) srcMatch
                                else "${BdixNetworkFactory.originOf(finalUrl).orEmpty()}/${srcMatch.trimStart('/')}"
                                StreamProbeOutcome(BdixNetworkFactory.normalizeMediaUrl(abs), verifiedPlayable = true)
                            } else {
                                StreamProbeOutcome(finalUrl, verifiedPlayable = false, note = "No playable video found inside folder")
                            }
                        } else {
                            StreamProbeOutcome(finalUrl, verifiedPlayable = false, note = "Server returned HTML page instead of video file")
                        }
                    }

                    // 416 Range Not Satisfiable / 405 Method/Range quirks: file exists, let ExoPlayer play directly!
                    code == 416 || code == 405 || code == 501 ->
                        StreamProbeOutcome(finalUrl, verifiedPlayable = true)

                    else ->
                        StreamProbeOutcome(finalUrl, verifiedPlayable = false, note = "Server responded HTTP $code")
                }
            }
        } catch (err: Exception) {
            StreamProbeOutcome(url, verifiedPlayable = false, note = err.message?.take(120))
        }
    }

    private fun resolveDirectLinkFromCirclePostUrl(postUrl: String): String? {
        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()
        val raw = fetchCircleJson(client, postUrl, 768 * 1024) ?: return null
        return CircleFtpApi.extractDirectStreamUrl(postUrl, raw)
    }

    /**
     * Scans the parent directory of an HTTP/h5ai video stream URL (with a short 1.8s timeout)
     * to discover multiple external `.srt`/`.vtt`/`.ass` subtitles and `.mka`/`.ac3`/`.aac` audio tracks.
     */
    private fun scanHttpParentDirectoryForTracks(videoUrl: String): Pair<List<ExternalTrack>, List<ExternalTrack>> {
        val parentUrl = videoUrl.substringBeforeLast('/', "")
            .takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            ?.let { "$it/" } ?: return emptyList<ExternalTrack>() to emptyList()

        val fastClient = baseClient.newBuilder()
            .connectTimeout(1800, TimeUnit.MILLISECONDS)
            .readTimeout(2000, TimeUnit.MILLISECONDS)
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
     * Fetches and parses an HTML or h5ai Direct Link directory from `*.circleftp.net`,
     * transparently falling back to its verified `15.1.x.x` BDIX direct IP and optional fallback path.
     * Uses an 8 MB read cap so large year/archive folders (2,000+ titles) are never truncated.
     */
    private fun fetchDirectLinkEntries(
        client: OkHttpClient,
        url: String,
        fallbackUrl: String? = null
    ): List<DirectoryEntry> {
        val candidates = buildList {
            val primary = BdixNetworkFactory.normalizeMediaUrl(if (url.endsWith("/")) url else "$url/")
            add(primary)
            CircleFtpApi.toDirectIpUrl(primary)?.let { add(BdixNetworkFactory.normalizeMediaUrl(it)) }
            if (!fallbackUrl.isNullOrBlank()) {
                val fb = BdixNetworkFactory.normalizeMediaUrl(if (fallbackUrl.endsWith("/")) fallbackUrl else "$fallbackUrl/")
                add(fb)
                CircleFtpApi.toDirectIpUrl(fb)?.let { add(BdixNetworkFactory.normalizeMediaUrl(it)) }
            }
        }.distinct()

        for (candidate in candidates) {
            val entries = runCatching {
                val req = Request.Builder().url(candidate).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList<DirectoryEntry>()
                    val finalUrl = BdixNetworkFactory.normalizeMediaUrl(resp.request.url.toString())
                    val html = BdixServerScanner.readCappedString(resp.body, 8 * 1024 * 1024)
                    if (html.isBlank()) return@use emptyList<DirectoryEntry>()
                    val parsed = HttpDirectoryParser.parseHtmlListing(html, finalUrl)
                    if (parsed.isNotEmpty()) parsed
                    else if (HttpDirectoryParser.isH5aiHtml(html)) {
                        val pathOnly = runCatching { URI(finalUrl).rawPath }.getOrNull()?.ifBlank { "/" } ?: "/"
                        val h5aiRoot = computeH5aiApiRoot(finalUrl)
                        val payload = """{"action":"get","items":{"href":"$pathOnly","what":1}}"""
                            .toRequestBody("application/json; charset=utf-8".toMediaType())
                        val postReq = Request.Builder().url(h5aiRoot).post(payload).build()
                        client.newCall(postReq).execute().use { pResp ->
                            if (!pResp.isSuccessful) emptyList()
                            else HttpDirectoryParser.parseH5aiJson(
                                BdixServerScanner.readCappedString(pResp.body, 8 * 1024 * 1024),
                                finalUrl
                            )
                        }
                    } else emptyList()
                }
            }.getOrDefault(emptyList())

            if (entries.isNotEmpty()) return entries
        }
        return emptyList()
    }

    /**
     * Full CircleFTP sync: runs BOTH the CircleFTP REST API crawler (`new.circleftp.net:5000/api`)
     * AND all 29 non-Games/non-Software Direct Link directories (`index`, `index1`, `index2`, `ftp3..ftp17`)
     * concurrently with uncapped BDIX bandwidth!
     */
    private suspend fun crawlCircleFtpComplete(
        server: BdixServerEntity,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult = coroutineScope {
        val apiJob = async {
            runCatching { crawlCircleFtpApi(server, maxItems, onProgress) }
                .getOrDefault(CrawlResult(emptyList(), emptyList(), 0, 0))
        }
        val directJob = async {
            runCatching { crawlCircleFtpDirectLinks(server, onProgress) }
                .getOrDefault(emptyList())
        }

        val apiResult = apiJob.await()
        val directItems = directJob.await()

        // Put API items first (they carry CircleFTP thumbnails & descriptions), followed by all Direct Link items
        val combined = (apiResult.items + directItems).distinctBy { it.id }
        val movieCount = combined.count { it.mediaType == MediaType.MOVIE }
        val seriesCount = combined.count { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW }

        onProgress(
            CrawlProgress(
                server.id,
                server.name,
                "Loaded $movieCount Movies & $seriesCount TV Series (API + Direct Links)",
                CircleFtpDirectLinks.SOURCES.size,
                combined.size,
                isFinished = true
            )
        )

        CrawlResult(
            items = combined,
            episodes = apiResult.episodes,
            movieCount = movieCount,
            seriesCount = seriesCount
        )
    }

    /**
     * High-speed parallel indexer for ALL 29 non-Games/non-Software directories in CircleFTP's
     * 3-line menu -> "Direct Link" (`index`, `index1`, `index2`, `ftp3..ftp17`).
     * Steps into Year/Alphabet/Language container directories in parallel (16 concurrent sockets)
     * and indexes every individual Movie, TV Series, Anime, Indian TV Show, Award Show, WWE,
     * Documentary, and Tutorial folder/file with zero bandwidth throttling.
     */
    suspend fun crawlCircleFtpDirectLinks(
        server: BdixServerEntity,
        onProgress: (CrawlProgress) -> Unit = {}
    ): List<MediaItemEntity> = withContext(Dispatchers.IO) {
        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val sem = Semaphore(16)
        val visitedUrls = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val discovered = java.util.Collections.synchronizedList(mutableListOf<MediaItemEntity>())
        var scannedDirs = 0
        val lock = Any()

        suspend fun scanDirectory(
            source: DirectLinkSource,
            dirUrl: String,
            fallbackUrl: String?,
            depth: Int,
            inheritedYear: Int?,
            pathContext: String
        ) {
            currentCoroutineContext().ensureActive()
            val normUrl = BdixNetworkFactory.normalizeMediaUrl(if (dirUrl.endsWith("/")) dirUrl else "$dirUrl/")
            if (!visitedUrls.add(normUrl)) return

            val entries = sem.withPermit {
                fetchDirectLinkEntries(client, normUrl, fallbackUrl)
            }
            if (entries.isEmpty()) return

            val dirCountNow = synchronized(lock) { ++scannedDirs }
            if (dirCountNow % 8 == 0) {
                onProgress(
                    CrawlProgress(
                        server.id,
                        server.name,
                        "Direct Link: ${source.title}",
                        dirCountNow,
                        discovered.size
                    )
                )
            }

            val childContainers = mutableListOf<Triple<String, Int?, String>>()

            for (entry in entries) {
                if (CircleFtpDirectLinks.isExcludedGamesOrSoftware(entry.name)) continue
                if (entry.isVideo) {
                    CircleFtpDirectLinks.buildMediaItem(server, source, entry, inheritedYear, pathContext)
                        ?.let { discovered += it }
                } else if (entry.isDirectory) {
                    val containerYear = CircleFtpDirectLinks.extractSingleYearFromContainer(entry.name) ?: inheritedYear
                    if (depth < source.maxGroupingDepth && CircleFtpDirectLinks.isGroupingFolder(entry.name, source)) {
                        childContainers += Triple(entry.url, containerYear, "$pathContext/${entry.name}")
                    } else {
                        CircleFtpDirectLinks.buildMediaItem(server, source, entry, containerYear, pathContext)
                            ?.let { discovered += it }
                    }
                }
            }

            if (childContainers.isNotEmpty()) {
                coroutineScope {
                    childContainers.map { (childUrl, childYear, childCtx) ->
                        async {
                            scanDirectory(source, childUrl, null, depth + 1, childYear, childCtx)
                        }
                    }.awaitAll()
                }
            }
        }

        coroutineScope {
            CircleFtpDirectLinks.SOURCES.map { source ->
                async {
                    runCatching {
                        scanDirectory(
                            source = source,
                            dirUrl = source.url,
                            fallbackUrl = source.fallbackUrl,
                            depth = 0,
                            inheritedYear = null,
                            pathContext = source.title
                        )
                    }
                }
            }.awaitAll()
        }

        val result = discovered.distinctBy { it.id }
        if (result.isNotEmpty()) {
            cachedDirectLinkItems = result
        }
        result
    }

    /**
     * Searches ALL CircleFTP Direct Link sections (except Games & Software) for [query].
     * Uses the live Direct Link cache if already populated, or indexes Direct Links on demand
     * if Search is opened before the background sync finishes.
     */
    suspend fun searchCircleFtpDirectLinksLive(
        server: BdixServerEntity,
        query: String
    ): List<MediaItemEntity> = withContext(Dispatchers.IO) {
        val normQuery = CircleFtpApi.normalizeMatchKey(query)
        val tokens = normQuery.split(" ").filter { it.length >= 2 }
        if (normQuery.length < 2) return@withContext emptyList()

        val pool = cachedDirectLinkItems.ifEmpty {
            runCatching { crawlCircleFtpDirectLinks(server) }.getOrDefault(emptyList())
        }
        if (pool.isEmpty()) return@withContext emptyList()

        pool.asSequence()
            .mapNotNull { item ->
                val titleNorm = CircleFtpApi.normalizeMatchKey(item.title)
                val fileNorm = CircleFtpApi.normalizeMatchKey(item.originalFileName)
                val metaNorm = "$titleNorm $fileNorm ${item.genres.lowercase()} ${item.language.lowercase()} ${item.releaseYear ?: ""}"
                val score = when {
                    titleNorm == normQuery || fileNorm == normQuery -> 120
                    titleNorm.startsWith(normQuery) || fileNorm.startsWith(normQuery) -> 95
                    titleNorm.contains(normQuery) || fileNorm.contains(normQuery) -> 75
                    tokens.isNotEmpty() && tokens.all { it in metaNorm } -> 55
                    else -> 0
                }
                if (score > 0) item to score else null
            }
            .sortedByDescending { it.second }
            .take(150)
            .map { it.first }
            .toList()
    }

    /**
     * On-demand Direct Link folder detail resolver:
     * Fetches the Movie or TV Series folder on `index/index1/index2/ftp3..ftp17.circleftp.net`,
     * recursively inspects Season folders in parallel, and extracts every direct video file,
     * Season/Episode entry, subtitle track (`.srt`/`.vtt`/`.ass`), and external audio file!
     */
    suspend fun resolveDirectLinkDetail(
        server: BdixServerEntity,
        item: MediaItemEntity
    ): PostDetailResult? = withContext(Dispatchers.IO) {
        val targetFolder = item.folderUrl.ifBlank { item.streamUrl }
        val client = baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        val rootEntries = fetchDirectLinkEntries(client, targetFolder)
        if (rootEntries.isEmpty()) return@withContext null

        val rootSubs = rootEntries.filter { it.isSubtitle }
            .map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }
        val rootAudios = rootEntries.filter { it.isAudio }
            .map { HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url) }
        val rootPoster = rootEntries.firstOrNull { it.isImage }?.url
        val rootVideos = rootEntries.filter { it.isVideo && !it.name.contains("sample", ignoreCase = true) }
        val subDirs = rootEntries.filter { it.isDirectory && !CircleFtpDirectLinks.isExcludedGamesOrSoftware(it.name) }
            .sortedBy { it.name.lowercase() }

        // Fetch child folders (e.g., Season 1, Season 2, S01 1080p, Episode packs) concurrently
        val sem = Semaphore(12)
        val childListings = if (subDirs.isNotEmpty()) {
            coroutineScope {
                subDirs.take(36).map { sub ->
                    async {
                        sem.withPermit {
                            sub to fetchDirectLinkEntries(client, sub.url)
                        }
                    }
                }.awaitAll()
            }
        } else emptyList()

        data class FoundVideo(
            val entry: DirectoryEntry,
            val folderName: String,
            val subs: List<ExternalTrack>,
            val audios: List<ExternalTrack>
        )

        val allVideos = mutableListOf<FoundVideo>()
        rootVideos.forEach { v -> allVideos += FoundVideo(v, item.originalFileName, rootSubs, rootAudios) }

        val deeperSubDirs = mutableListOf<Pair<String, DirectoryEntry>>()
        for ((subDir, entries) in childListings) {
            val sSubs = (rootSubs + entries.filter { it.isSubtitle }.map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }).distinctBy { it.url }
            val sAudios = (rootAudios + entries.filter { it.isAudio }.map { HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url) }).distinctBy { it.url }
            val sVideos = entries.filter { it.isVideo && !it.name.contains("sample", ignoreCase = true) }
            sVideos.forEach { v -> allVideos += FoundVideo(v, subDir.name, sSubs, sAudios) }
            if (sVideos.isEmpty()) {
                entries.filter { it.isDirectory && !CircleFtpDirectLinks.isExcludedGamesOrSoftware(it.name) }
                    .take(12)
                    .forEach { deeper -> deeperSubDirs += subDir.name to deeper }
            }
        }

        // Handle 2-level nesting (e.g. Series -> Season 1 -> 1080p -> episodes)
        if (deeperSubDirs.isNotEmpty() && allVideos.isEmpty()) {
            val deepListings = coroutineScope {
                deeperSubDirs.take(24).map { (parentName, deeper) ->
                    async {
                        sem.withPermit {
                            Triple(parentName, deeper, fetchDirectLinkEntries(client, deeper.url))
                        }
                    }
                }.awaitAll()
            }
            for ((parentName, deeper, entries) in deepListings) {
                val dSubs = (rootSubs + entries.filter { it.isSubtitle }.map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }).distinctBy { it.url }
                val dAudios = (rootAudios + entries.filter { it.isAudio }.map { HttpDirectoryParser.buildExternalAudioTrack(it.name, it.url) }).distinctBy { it.url }
                entries.filter { it.isVideo && !it.name.contains("sample", ignoreCase = true) }
                    .forEach { v -> allVideos += FoundVideo(v, "$parentName ${deeper.name}", dSubs, dAudios) }
            }
        }

        if (allVideos.isEmpty()) return@withContext null

        val isSeriesLike = item.mediaType == MediaType.TV_SERIES ||
            item.mediaType == MediaType.TV_SHOW ||
            allVideos.size > 1 && allVideos.any { fv ->
                val p = MediaMetadataParser.parse(fv.entry.name, fv.folderName)
                p.seasonNumber != null || p.episodeNumber != null ||
                    fv.folderName.contains("season", ignoreCase = true) ||
                    fv.folderName.contains("episode", ignoreCase = true)
            }

        if (isSeriesLike) {
            val seasonNumRegex = Regex("""(?i)(?:season|s)\s*[\._\-:]?\s*0?(\d{1,2})\b""")
            val episodes = allVideos.mapIndexed { idx, fv ->
                val parsed = MediaMetadataParser.parse(fv.entry.name, fv.folderName)
                val seasonNum = parsed.seasonNumber
                    ?: seasonNumRegex.find(fv.folderName)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: 1
                val epNum = parsed.episodeNumber ?: (idx + 1)
                val cleanEpTitle = fv.entry.name.substringBeforeLast('.').replace('.', ' ').replace('_', ' ').trim()
                EpisodeEntity(
                    id = MediaMetadataParser.deterministicId(item.id, "s$seasonNum", "e$epNum", fv.entry.url),
                    mediaItemId = item.id,
                    serverId = server.id,
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = cleanEpTitle.ifBlank { "Episode $epNum" },
                    streamUrl = fv.entry.url,
                    subtitleUrl = fv.subs.firstOrNull()?.url,
                    subtitleTracksJson = json.encodeToString(fv.subs),
                    audioTracksJson = json.encodeToString(fv.audios),
                    fileName = fv.entry.name,
                    quality = parsed.quality ?: item.quality,
                    fileSizeBytes = fv.entry.sizeBytes
                )
            }.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }, { it.fileName }))

            val updated = item.copy(
                mediaType = MediaType.TV_SERIES,
                streamUrl = episodes.first().streamUrl,
                posterUrl = item.posterUrl ?: rootPoster,
                quality = item.quality ?: episodes.firstOrNull()?.quality,
                seasonCount = episodes.map { it.seasonNumber }.distinct().size,
                episodeCount = episodes.size
            )
            PostDetailResult(updated, episodes)
        } else {
            val main = allVideos.maxByOrNull { it.entry.sizeBytes ?: 0L } ?: allVideos.first()
            val parsed = MediaMetadataParser.parse(main.entry.name, main.folderName)
            val updated = item.copy(
                mediaType = MediaType.MOVIE,
                streamUrl = main.entry.url,
                originalFileName = main.entry.name,
                subtitleUrl = main.subs.firstOrNull()?.url ?: item.subtitleUrl,
                subtitleTracksJson = json.encodeToString(main.subs),
                audioTracksJson = json.encodeToString(main.audios),
                posterUrl = item.posterUrl ?: rootPoster,
                quality = item.quality ?: parsed.quality,
                fileSizeBytes = main.entry.sizeBytes ?: item.fileSizeBytes
            )
            PostDetailResult(updated, emptyList())
        }
    }

    /**
     * Complete Real-Time CircleFTP REST API (`http://new.circleftp.net:5000/api`) crawler:
     * 1. Fetches `/api/home-page/getHomePagePosts` (most visited, latest uploads, all category shelves).
     * 2. Fetches `/api/categories` to discover ALL dynamic movie/series categories on CircleFTP.
     * 3. Concurrently fetches every Movie & TV Series category (`categoryExact=<id>&page=1&order=desc&limit=40`)
     *    plus general latest posts (`page=1..3&limit=50`) with uncapped concurrency (`Semaphore(16)`).
     * 4. Eagerly resolves direct playable links & episodes for the top titles so playback starts instantly.
     */
    private suspend fun crawlCircleFtpApi(
        server: BdixServerEntity,
        maxItems: Int,
        onProgress: (CrawlProgress) -> Unit
    ): CrawlResult {
        val apiBase = server.baseUrl.trimEnd('/')
        val uploadsBase = CircleFtpApi.uploadsBaseFromApi(apiBase)
        val client = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        onProgress(CrawlProgress(server.id, server.name, "Fetching CircleFTP live homepage & categories...", 1, 0))

        // Linked map preserving discovery order & deduplicating by CircleFTP post ID
        val collected = linkedMapOf<String, Pair<JsonObject, CircleFtpCategorySpec?>>()

        fun recordPost(obj: JsonObject, hint: CircleFtpCategorySpec?) {
            val id = with(CircleFtpApi) { obj.str("id", "_id") } ?: return
            val existing = collected[id]
            if (existing == null) {
                collected[id] = obj to hint
            } else if (existing.second == null && hint != null) {
                collected[id] = existing.first to hint
            }
        }

        // Stage 1: Fetch HomePage feed + live categories list concurrently
        val (homeRaw, categoriesRaw) = coroutineScope {
            val homeJob = async { fetchCircleJson(client, "$apiBase/home-page/getHomePagePosts", 4 * 1024 * 1024) }
            val catsJob = async { fetchCircleJson(client, "$apiBase/categories", 1024 * 1024) }
            homeJob.await() to catsJob.await()
        }

        if (homeRaw != null) {
            CircleFtpApi.parseHomePagePosts(homeRaw).forEach { (obj, hint) ->
                recordPost(obj, hint)
            }
        }

        val dynamicCats = categoriesRaw?.let { CircleFtpApi.parseCategories(it) }.orEmpty()
        val allCategories = (
            CircleFtpApi.DEFAULT_MOVIE_CATEGORIES +
                CircleFtpApi.DEFAULT_SERIES_CATEGORIES +
                CircleFtpApi.DEFAULT_TV_SHOW_CATEGORIES +
                dynamicCats
            ).distinctBy { it.id }

        onProgress(
            CrawlProgress(
                server.id,
                server.name,
                "Loading ${allCategories.size} CircleFTP categories & Direct Links...",
                2,
                collected.size
            )
        )

        // Stage 2: Concurrently fetch Page 1 of ALL Movie & TV Series categories + latest general pages (uncapped concurrency)
        val fetchSem = Semaphore(16)
        var fetchedPages = 2
        val lock = Any()

        val fetchedBatches = coroutineScope {
            val catJobs = allCategories.map { cat ->
                async {
                    fetchSem.withPermit {
                        currentCoroutineContext().ensureActive()
                        val url = "$apiBase/posts?categoryExact=${cat.id}&page=1&order=desc&limit=40"
                        val raw = fetchCircleJson(client, url, 3 * 1024 * 1024)
                        val posts = if (raw != null) CircleFtpApi.parsePostsPage(raw).posts else emptyList()
                        val progressNow: Pair<Int, String>
                        synchronized(lock) {
                            fetchedPages++
                            progressNow = fetchedPages to cat.name
                        }
                        onProgress(CrawlProgress(server.id, server.name, progressNow.second, progressNow.first, collected.size + posts.size))
                        posts.map { it to (cat as CircleFtpCategorySpec?) }
                    }
                }
            }
            val latestJobs = listOf(1, 2, 3).map { pageNum ->
                async {
                    fetchSem.withPermit {
                        currentCoroutineContext().ensureActive()
                        val url = "$apiBase/posts?order=desc&page=$pageNum&limit=50"
                        val raw = fetchCircleJson(client, url, 3 * 1024 * 1024)
                        val posts = if (raw != null) CircleFtpApi.parsePostsPage(raw).posts else emptyList()
                        posts.map { it to (null as CircleFtpCategorySpec?) }
                    }
                }
            }
            (catJobs + latestJobs).awaitAll()
        }

        fetchedBatches.forEach { batch ->
            batch.forEach { (obj, hint) -> recordPost(obj, hint) }
        }

        // Stage 3: Parse every post safely (one malformed post can NEVER abort the catalog!)
        val parsedEntries = mutableListOf<Pair<MediaItemEntity, JsonObject>>()
        for ((_, pair) in collected) {
            currentCoroutineContext().ensureActive()
            if (parsedEntries.size >= maxItems) break
            val (summaryObj, hint) = pair
            val item = runCatching {
                CircleFtpApi.parseSummaryPost(server, apiBase, uploadsBase, summaryObj, hint)
            }.getOrNull() ?: continue
            parsedEntries += item to summaryObj
        }

        val mediaItems = mutableListOf<MediaItemEntity>()
        val allEpisodes = mutableListOf<EpisodeEntity>()
        val eagerIndices = mutableSetOf<Int>()

        // Pick up to 6 movies + 6 series to eagerly resolve direct playable links right away
        var eagerMovies = 0
        var eagerSeries = 0
        parsedEntries.forEachIndexed { idx, (item, summaryObj) ->
            val hasEmbeddedContent = hasUsableCircleContent(summaryObj)
            if (!hasEmbeddedContent && item.remotePostId != null) {
                if (item.mediaType == MediaType.MOVIE && eagerMovies < 6) {
                    eagerIndices += idx
                    eagerMovies++
                } else if (item.mediaType == MediaType.TV_SERIES && eagerSeries < 6) {
                    eagerIndices += idx
                    eagerSeries++
                }
            }
        }

        // Concurrently resolve the eager top titles
        val detailSem = Semaphore(12)
        val eagerResults: Map<Int, PostDetailResult?> = coroutineScope {
            eagerIndices.map { idx ->
                async {
                    detailSem.withPermit {
                        val baseItem = parsedEntries[idx].first
                        val postId = baseItem.remotePostId ?: return@withPermit idx to null
                        val raw = fetchCircleJson(client, "$apiBase/posts/$postId", 1024 * 1024) ?: return@withPermit idx to null
                        val parsed = runCatching {
                            val dObj = with(CircleFtpApi) { json.parseToJsonElement(raw).asObj() } ?: return@runCatching null
                            CircleFtpApi.parsePostDetail(server, apiBase, uploadsBase, baseItem, dObj)
                        }.getOrNull()
                        idx to parsed
                    }
                }
            }.awaitAll().toMap()
        }

        parsedEntries.forEachIndexed { idx, (baseItem, summaryObj) ->
            val resolved: PostDetailResult? = when {
                hasUsableCircleContent(summaryObj) -> runCatching {
                    CircleFtpApi.parsePostDetail(server, apiBase, uploadsBase, baseItem, summaryObj)
                }.getOrNull()
                idx in eagerResults -> eagerResults[idx]
                else -> null
            }
            if (resolved != null) {
                mediaItems += resolved.updatedItem
                allEpisodes += resolved.episodes
            } else {
                mediaItems += baseItem
            }
        }

        val dedupItems = mediaItems.distinctBy { it.id }
        val movieCount = dedupItems.count { it.mediaType == MediaType.MOVIE }
        val seriesCount = dedupItems.count { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW }

        return CrawlResult(
            items = dedupItems,
            episodes = allEpisodes.distinctBy { it.id },
            movieCount = movieCount,
            seriesCount = seriesCount
        )
    }

    private fun hasUsableCircleContent(obj: JsonObject): Boolean {
        val el = obj["content"] ?: return false
        if (el is JsonNull) return false
        if (el is JsonArray) return el.isNotEmpty()
        if (el is JsonPrimitive) {
            val s = el.content.trim()
            return s.isNotBlank() && !s.equals("null", ignoreCase = true) &&
                (s.startsWith("http", true) || s.startsWith("/"))
        }
        return false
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
            val root = with(CircleFtpApi) { json.parseToJsonElement(raw).asObj() } ?: return CrawlResult(emptyList(), emptyList(), 0, 0)
            val arr = with(CircleFtpApi) { root["Items"].asArr() } ?: return CrawlResult(emptyList(), emptyList(), 0, 0)

            for (el in arr) {
                currentCoroutineContext().ensureActive()
                val obj = with(CircleFtpApi) { el.asObj() } ?: continue
                val embyId = with(CircleFtpApi) { obj.str("Id") } ?: continue
                val name = with(CircleFtpApi) { obj.str("Name") } ?: continue
                val typeStr = with(CircleFtpApi) { obj.str("Type") } ?: "Movie"
                val mediaType = if (typeStr.equals("Series", ignoreCase = true)) MediaType.TV_SERIES else MediaType.MOVIE
                val year = with(CircleFtpApi) { obj["ProductionYear"].asInt() }
                val rating = with(CircleFtpApi) { obj["CommunityRating"].asDouble() }
                val overview = with(CircleFtpApi) { obj.str("Overview") }
                val path = with(CircleFtpApi) { obj.str("Path") } ?: name
                val genres = with(CircleFtpApi) {
                    obj["Genres"].asArr()?.mapNotNull { it.asStr() }
                }?.ifEmpty { listOf("Uncategorized") } ?: listOf("Uncategorized")
                val imdbId = with(CircleFtpApi) { obj["ProviderIds"].asObj()?.str("Imdb") }
                val runtimeMins = with(CircleFtpApi) { obj["RunTimeTicks"].asStr()?.toLongOrNull() }?.let { (it / 600_000_000L).toInt() }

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
                    val obj = with(CircleFtpApi) { json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 64 * 1024)).asObj() } ?: return null
                    val tok = with(CircleFtpApi) { obj.str("AccessToken") } ?: return null
                    val uid = with(CircleFtpApi) { obj["User"].asObj()?.str("Id") } ?: return null
                    tok to uid
                }
            }.getOrNull()
            if (res != null) return res
        }

        return runCatching {
            val req = Request.Builder().url("$cleanBase/Users/Public").header("X-Emby-Authorization", authHeader).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val users = with(CircleFtpApi) { json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 64 * 1024)).asArr() } ?: return null
                val guest = users.firstOrNull { with(CircleFtpApi) { it.asObj()?.str("HasPassword") == "false" } }?.let { with(CircleFtpApi) { it.asObj() } }
                    ?: users.firstOrNull()?.let { with(CircleFtpApi) { it.asObj() } } ?: return null
                val guestName = with(CircleFtpApi) { guest.str("Name") } ?: return null
                val payload = """{"Username":"$guestName","Pw":""}"""
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val loginReq = Request.Builder().url("$cleanBase/Users/AuthenticateByName").header("X-Emby-Authorization", authHeader).post(payload).build()
                client.newCall(loginReq).execute().use { loginResp ->
                    if (!loginResp.isSuccessful) return null
                    val obj = with(CircleFtpApi) { json.parseToJsonElement(BdixServerScanner.readCappedString(loginResp.body, 64 * 1024)).asObj() } ?: return null
                    val tok = with(CircleFtpApi) { obj.str("AccessToken") } ?: return null
                    val uid = with(CircleFtpApi) { obj["User"].asObj()?.str("Id") } ?: return null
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
                val arr = with(CircleFtpApi) {
                    json.parseToJsonElement(BdixServerScanner.readCappedString(resp.body, 512 * 1024))
                        .asObj()?.get("Items").asArr()
                } ?: return emptyList()
                arr.mapIndexedNotNull { idx, el ->
                    val obj = with(CircleFtpApi) { el.asObj() } ?: return@mapIndexedNotNull null
                    val epId = with(CircleFtpApi) { obj.str("Id") } ?: return@mapIndexedNotNull null
                    val seasonNum = with(CircleFtpApi) { obj["ParentIndexNumber"].asInt() } ?: 1
                    val epNum = with(CircleFtpApi) { obj["IndexNumber"].asInt() } ?: (idx + 1)
                    val epName = with(CircleFtpApi) { obj.str("Name") } ?: "Episode $epNum"
                    val fileName = with(CircleFtpApi) { obj.str("Path") }?.substringAfterLast('/') ?: epName
                    EpisodeEntity(
                        id = MediaMetadataParser.deterministicId(serverId, epId),
                        mediaItemId = mediaItemId,
                        serverId = serverId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        title = epName,
                        streamUrl = "$cleanBase/Videos/$epId/stream?static=true$tokenQuery",
                        fileName = fileName,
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
