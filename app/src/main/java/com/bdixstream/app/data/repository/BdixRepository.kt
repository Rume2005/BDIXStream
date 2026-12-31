package com.bdixstream.app.data.repository

import android.content.Context
import com.bdixstream.app.data.local.BdixDatabase
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.local.SettingsStore
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.data.remote.BdixMediaCrawler
import com.bdixstream.app.data.remote.BdixServerRegistry
import com.bdixstream.app.data.remote.BdixServerScanner
import com.bdixstream.app.data.remote.CircleFtpApi
import com.bdixstream.app.data.remote.CircleFtpDirectLinks
import com.bdixstream.app.data.remote.CircleFtpPreloadedCatalog
import com.bdixstream.app.data.remote.DirectLinkListingResult
import com.bdixstream.app.data.remote.MetadataEnricher
import com.bdixstream.app.data.remote.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class CircleSyncSummary(
    val server: BdixServerEntity,
    val isOnline: Boolean,
    val syncedTitleCount: Int,
    val errorMessage: String? = null
)

/**
 * Dedicated CircleFTP (`http://new.circleftp.net/`) repository:
 * - Zero multi-BDIX scanning or low-latency server auto-switching.
 * - Immediately seeds curated Movies, TV Series, and TV Shows (with IMDb ratings & synopses)
 *   whose streams resolve and play directly from `http://new.circleftp.net/`.
 * - Live-syncs real-time CircleFTP categories, supports infinite pagination & live website search,
 *   and enriches missing posters/IMDb ratings/synopses automatically.
 */
class BdixRepository(
    private val context: Context,
    private val database: BdixDatabase,
    private val settingsStore: SettingsStore,
    private val scanner: BdixServerScanner,
    private val crawler: BdixMediaCrawler,
    private val enricher: MetadataEnricher
) {
    private val serverDao = database.serverDao()
    private val mediaDao = database.mediaDao()
    private val episodeDao = database.episodeDao()

    val serversFlow: Flow<List<BdixServerEntity>> = serverDao.observeAllServers()
    val allMediaFlow: Flow<List<MediaItemEntity>> = mediaDao.observeAllMedia()
    val continueWatchingFlow: Flow<List<MediaItemEntity>> = mediaDao.observeContinueWatching()
    val watchHistoryFlow: Flow<List<MediaItemEntity>> = mediaDao.observeWatchHistory()
    val watchLaterFlow: Flow<List<MediaItemEntity>> = mediaDao.observeWatchLater()
    val likedContentFlow: Flow<List<MediaItemEntity>> = mediaDao.observeLikedContent()
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    fun observeMediaById(id: String): Flow<MediaItemEntity?> = mediaDao.observeMediaById(id)
    fun observeEpisodesForSeries(mediaId: String): Flow<List<EpisodeEntity>> =
        episodeDao.observeEpisodesForSeries(mediaId)

    suspend fun getMediaById(id: String): MediaItemEntity? = mediaDao.getMediaById(id)
    suspend fun getEpisodesForSeries(mediaId: String): List<EpisodeEntity> =
        episodeDao.getEpisodesForSeries(mediaId)

    suspend fun resolvePlayableStream(
        rawUrl: String,
        existingSubtitles: List<ExternalTrack> = emptyList(),
        existingAudioTracks: List<ExternalTrack> = emptyList()
    ): ResolvedStream = crawler.resolvePlayableStream(rawUrl, existingSubtitles, existingAudioTracks)

    /**
     * Ensures the app runs exclusively against CircleFTP (`http://new.circleftp.net/`) and
     * purges any legacy preloaded or non-API catalog rows so ONLY content actually available on
     * CircleFTP's live API is shown in the catalog.
     */
    suspend fun initializeIfNeeded() = withContext(Dispatchers.IO) {
        val circleDefault = BdixServerRegistry.circleFtpServer()
        val existingServers = serverDao.getAllServers()
        for (srv in existingServers) {
            if (srv.id != BdixServerRegistry.CIRCLEFTP_PRIMARY_ID) {
                episodeDao.deleteByServer(srv.id)
                mediaDao.deleteByServer(srv.id)
                serverDao.deleteServer(srv.id)
            }
        }
        if (existingServers.none { it.id == BdixServerRegistry.CIRCLEFTP_PRIMARY_ID }) {
            serverDao.upsertServer(circleDefault)
        }
        settingsStore.updateSettings {
            it.copy(
                activeServerId = BdixServerRegistry.CIRCLEFTP_PRIMARY_ID,
                autoConnectLowestLatency = false
            )
        }

        // Purge legacy preloaded & Direct Link folder catalog entries so ONLY real CircleFTP API titles show
        runCatching { mediaDao.purgeNonApiCatalogItems() }
    }

    /**
     * Prevents unnecessary re-syncing every time the app opens:
     * Returns true ONLY if CircleFTP has no live API titles yet or last sync was > 6 hours ago.
     */
    suspend fun shouldAutoSyncOnLaunch(): Boolean = withContext(Dispatchers.IO) {
        val server = serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID) ?: return@withContext true
        val liveCount = runCatching { mediaDao.countLiveApiItems() }.getOrDefault(0)
        if (liveCount < 10) return@withContext true
        val lastSynced = server.lastSyncedAt ?: return@withContext true
        (System.currentTimeMillis() - lastSynced) >= AUTO_SYNC_COOLDOWN_MS
    }

    /**
     * Records a video played from the top-left 3-line "More" Direct Link browser directly into
     * Watch History (with `dlhist:` marker so it appears in Watch History / Continue Watching
     * without cluttering the live CircleFTP API catalog).
     */
    suspend fun recordDirectLinkWatchHistory(
        title: String,
        fileUrl: String,
        fileName: String,
        serverTag: String,
        mediaType: MediaType,
        subtitleTracksJson: String,
        audioTracksJson: String
    ): MediaItemEntity = withContext(Dispatchers.IO) {
        val normalizedUrl = com.bdixstream.app.data.remote.BdixNetworkFactory.normalizeMediaUrl(fileUrl)
        val itemId = com.bdixstream.app.data.parser.MediaMetadataParser.deterministicId(
            BdixServerRegistry.CIRCLEFTP_PRIMARY_ID,
            "dlhist",
            normalizedUrl
        )
        val existing = mediaDao.getMediaById(itemId)
        val now = System.currentTimeMillis()
        val parsed = com.bdixstream.app.data.parser.MediaMetadataParser.parse(fileName, normalizedUrl)
        val entity = existing?.copy(
            title = title.ifBlank { existing.title },
            streamUrl = normalizedUrl,
            subtitleTracksJson = subtitleTracksJson,
            audioTracksJson = audioTracksJson,
            lastPlayedAt = now
        ) ?: MediaItemEntity(
            id = itemId,
            serverId = BdixServerRegistry.CIRCLEFTP_PRIMARY_ID,
            serverName = "CircleFTP • $serverTag",
            title = title.ifBlank { parsed.cleanTitle.ifBlank { fileName } },
            originalFileName = fileName,
            mediaType = mediaType,
            streamUrl = normalizedUrl,
            folderUrl = normalizedUrl.substringBeforeLast('/', normalizedUrl) + "/",
            remotePostId = "$DIRECT_LINK_HISTORY_PREFIX$normalizedUrl",
            language = parsed.language.takeIf { it != "Unknown" } ?: "English",
            genres = parsed.genres.joinToString(", ").ifBlank { "Direct Link" },
            primaryGenre = parsed.genres.firstOrNull() ?: "Direct Link",
            releaseYear = parsed.releaseYear,
            quality = parsed.quality,
            subtitleTracksJson = subtitleTracksJson,
            audioTracksJson = audioTracksJson,
            lastPlayedAt = now
        )
        mediaDao.upsert(entity)
        entity
    }

    /**
     * Live on-demand Direct Link folder listing for the top-left 3-line "More" menu.
     */
    suspend fun browseDirectLinkDirectory(
        url: String,
        fallbackUrl: String? = null
    ): DirectLinkListingResult = crawler.browseDirectLinkDirectory(url, fallbackUrl)

    /**
     * Lightweight real-time CircleFTP ping check (measures ms latency without full sync).
     * Shown inside the Me tab alongside manual Sync.
     */
    suspend fun pingCircleFtp(): BdixServerEntity = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val baseServer = serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
            ?: BdixServerRegistry.circleFtpServer()
        val probed = scanner.probeServer(baseServer, settings.probeTimeoutMs.coerceAtLeast(3500))
        val updated = if (probed.status != ServerStatus.ONLINE) {
            probed.copy(lastError = CIRCLE_FTP_NOT_BDIX_ERROR)
        } else {
            probed.copy(lastError = null)
        }
        serverDao.upsertServer(updated)
        updated
    }

    /**
     * Automatically loads missing posters in smooth background batches without triggering UI stutter.
     */
    suspend fun hydrateMissingPosters(limit: Int = 48): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        if (!settings.enableTvMazeEnrichment && settings.omdbApiKey.isBlank() && settings.tmdbApiKey.isBlank()) {
            return@withContext 0
        }
        val missing = mediaDao.getMediaMissingPosters(limit)
        if (missing.isEmpty()) return@withContext 0

        val sem = Semaphore(6)
        var hydratedCount = 0
        missing.chunked(12).forEach { batch ->
            val updatedBatch = coroutineScope {
                batch.map { item ->
                    async {
                        sem.withPermit {
                            val updated = runCatching { enricher.enrichPosterFast(item, settings) }.getOrDefault(item)
                            if (!updated.posterUrl.isNullOrBlank() && updated.posterUrl != item.posterUrl) updated else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (updatedBatch.isNotEmpty()) {
                mediaDao.upsertAll(updatedBatch)
                hydratedCount += updatedBatch.size
            }
        }
        hydratedCount
    }

    /**
     * Connects directly to CircleFTP (`http://new.circleftp.net:5000/api` with `15.1.1.50:5000` failover),
     * syncs ONLY live available Movies & TV Series from the CircleFTP API.
     */
    suspend fun syncCircleFtpDirect(
        onCrawlProgress: (CrawlProgress) -> Unit = {}
    ): CircleSyncSummary = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val baseServer = serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
            ?: BdixServerRegistry.circleFtpServer()

        val probed = scanner.probeServer(baseServer, settings.probeTimeoutMs.coerceAtLeast(3500))
        serverDao.upsertServer(probed)

        val targetServer = if (probed.status == ServerStatus.ONLINE) probed else baseServer

        return@withContext try {
            val synced = syncServer(targetServer, onCrawlProgress)
            val refreshed = serverDao.getServerById(targetServer.id) ?: targetServer
            val connected = refreshed.status == ServerStatus.ONLINE || synced > 0
            if (!connected) {
                serverDao.updateServerSyncError(targetServer.id, CIRCLE_FTP_NOT_BDIX_ERROR)
            }
            CircleSyncSummary(
                server = if (connected) refreshed.copy(lastError = null) else refreshed.copy(status = ServerStatus.OFFLINE, lastError = CIRCLE_FTP_NOT_BDIX_ERROR),
                isOnline = connected,
                syncedTitleCount = synced,
                errorMessage = if (connected) null else CIRCLE_FTP_NOT_BDIX_ERROR
            )
        } catch (_: Exception) {
            serverDao.upsertServer(targetServer.copy(status = ServerStatus.OFFLINE, latencyMs = null, lastError = CIRCLE_FTP_NOT_BDIX_ERROR))
            CircleSyncSummary(
                server = targetServer.copy(status = ServerStatus.OFFLINE, latencyMs = null, lastError = CIRCLE_FTP_NOT_BDIX_ERROR),
                isOnline = false,
                syncedTitleCount = 0,
                errorMessage = CIRCLE_FTP_NOT_BDIX_ERROR
            )
        }
    }

    /**
     * Live CircleFTP pagination for Movies or TV Series tabs.
     */
    suspend fun loadMoreCircleFtpMedia(
        mediaType: MediaType,
        nextPage: Int
    ): Pair<Int, Boolean> = withContext(Dispatchers.IO) {
        val circleServer = serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
            ?: BdixServerRegistry.circleFtpServer()

        val batch = crawler.fetchCircleFtpPageBatch(circleServer, mediaType, nextPage)
        if (batch.items.isEmpty()) return@withContext (0 to false)

        val existing = mediaDao.getMediaByServer(circleServer.id)
        val merged = mergeDedupingPreloaded(batch.items, existing)
        val existingIds = existing.mapTo(mutableSetOf()) { it.id }
        val newlyAdded = merged.count { it.id !in existingIds }
        merged.chunked(250).forEach { mediaDao.upsertAll(it) }
        refreshServerCountsFromDb(circleServer.id)
        newlyAdded to batch.hasMorePages
    }

    /**
     * Fast, crash-safe real-time CircleFTP REST API search (`GET /api/posts?searchTerm=...`).
     * Never launches heavy Direct Link crawls while typing.
     */
    suspend fun searchLiveOnCircleFtp(query: String): List<MediaItemEntity> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        val circleServer = serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
            ?: BdixServerRegistry.circleFtpServer()

        val found = try {
            crawler.searchCircleFtpLive(circleServer, clean)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        if (found.isEmpty()) return@withContext emptyList()

        val existing = mediaDao.getMediaByServer(circleServer.id)
        val merged = mergeDedupingPreloaded(found, existing)
        merged.chunked(250).forEach { chunk -> mediaDao.upsertAll(chunk) }
        refreshServerCountsFromDb(circleServer.id)
        merged
    }

    /**
     * Real-time detail loader:
     * 1. Resolves preloaded `circleftp://resolve?...` OR `/api/posts/{id}` items into real playable
     *    CircleFTP streams & ALL Seasons/Episodes directly from `http://new.circleftp.net/`.
     * 2. Enriches missing IMDb rating, poster, or synopsis on the fly via zero-key IMDb/TVMaze/Wikipedia.
     */
    suspend fun ensureRealTimeDetailsLoaded(mediaId: String): MediaItemEntity? = withContext(Dispatchers.IO) {
        var item = mediaDao.getMediaById(mediaId) ?: return@withContext null
        val server = serverDao.getServerById(item.serverId) ?: BdixServerRegistry.circleFtpServer()

        val isDirectLinkFolder = CircleFtpDirectLinks.isDirectLinkFolderItem(item)
        val existingEps = episodeDao.getEpisodesForSeries(item.id)
        val needsStreamResolve = isDirectLinkFolder ||
            CircleFtpApi.isCircleResolveUrl(item.streamUrl) ||
            item.streamUrl.contains("/api/posts/", ignoreCase = true) ||
            ((item.mediaType == MediaType.TV_SERIES || item.mediaType == MediaType.TV_SHOW) &&
                existingEps.isEmpty())

        if (needsStreamResolve) {
            val detail = if (isDirectLinkFolder) {
                crawler.resolveDirectLinkDetail(server, item)
                    ?: crawler.fetchCircleFtpPostDetail(server, item)
            } else {
                crawler.fetchCircleFtpPostDetail(server, item)
            }
            if (detail != null) {
                item = detail.updatedItem.copy(
                    id = item.id,
                    title = item.title,
                    isFavorite = item.isFavorite,
                    isWatchLater = item.isWatchLater,
                    watchLaterAddedAt = item.watchLaterAddedAt,
                    lastPlayedAt = item.lastPlayedAt,
                    lastPositionMs = item.lastPositionMs,
                    durationMs = item.durationMs,
                    imdbRating = item.imdbRating ?: detail.updatedItem.imdbRating,
                    imdbVotes = item.imdbVotes ?: detail.updatedItem.imdbVotes,
                    imdbId = item.imdbId ?: detail.updatedItem.imdbId,
                    overview = item.overview ?: detail.updatedItem.overview,
                    posterUrl = detail.updatedItem.posterUrl ?: item.posterUrl
                )
                mediaDao.upsert(item)
                if (detail.episodes.isNotEmpty()) {
                    episodeDao.deleteByMedia(item.id)
                    detail.episodes.map { it.copy(mediaItemId = item.id) }
                        .chunked(250)
                        .forEach { chunk -> episodeDao.upsertAll(chunk) }
                }
            }
        }

        // Fill in missing poster, IMDb rating, or synopsis automatically
        if (item.posterUrl.isNullOrBlank() || item.imdbRating == null || item.overview.isNullOrBlank()) {
            val settings = settingsStore.getSettings()
            val enriched = enricher.enrich(item, settings)
            if (enriched != item) {
                item = enriched
                mediaDao.updateItem(item)
            }
        }

        item
    }

    suspend fun fetchNetworkDiagnostics(): NetworkDiagnostics =
        scanner.fetchNetworkDiagnostics(context)

    private suspend fun syncServer(
        server: BdixServerEntity,
        onProgress: (CrawlProgress) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val crawlResult = try {
            crawler.crawlServer(
                server = server,
                maxDepth = settings.maxCrawlDepth,
                maxItems = 1_200,
                onProgress = onProgress
            )
        } catch (err: Exception) {
            serverDao.updateServerSyncError(server.id, "Sync failed: ${err.message?.take(100)}")
            throw err
        }

        val existingList = mediaDao.getMediaByServer(server.id)
        val mergedItems = mergeDedupingPreloaded(crawlResult.items, existingList)

        if (mergedItems.isNotEmpty()) {
            mergedItems.chunked(500).forEach { chunk -> mediaDao.upsertAll(chunk) }
            if (crawlResult.episodes.isNotEmpty()) {
                val idRemap = buildEpisodeIdRemap(crawlResult.items, mergedItems)
                val mappedEps = crawlResult.episodes.map { ep ->
                    val newMediaId = idRemap[ep.mediaItemId] ?: ep.mediaItemId
                    ep.copy(mediaItemId = newMediaId)
                }
                mappedEps.chunked(500).forEach { chunk -> episodeDao.upsertAll(chunk) }
            }
            refreshServerCountsFromDb(server.id)
        }
        mergedItems.size
    }

    /**
     * Merges incoming live CircleFTP API posts & Direct Link titles with existing/preloaded Room items:
     * - Matches by exact ID OR by `(normalizedTitle, mediaType)` so preloaded entries automatically
     *   absorb live CircleFTP `remotePostId`, `streamUrl`, and `posterUrl` while keeping their curated
     *   IMDb rating, IMDb votes, synopsis, Favorites (Liked), Watch Later, and Watch History!
     */
    private fun mergeDedupingPreloaded(
        freshItems: List<MediaItemEntity>,
        existingList: List<MediaItemEntity>
    ): List<MediaItemEntity> {
        val existingById = existingList.associateBy { it.id }
        val existingByTitleKey = existingList.associateBy { titleMatchKey(it.title, it.mediaType) }

        val seenKeys = LinkedHashMap<String, MediaItemEntity>(freshItems.size)

        for (item in freshItems) {
            val matchKey = titleMatchKey(item.title, item.mediaType)
            val old = seenKeys[matchKey]
                ?: existingById[item.id]
                ?: existingByTitleKey[matchKey]

            val merged = if (old != null) {
                val oldHasDirectFile = !CircleFtpApi.isCircleResolveUrl(old.streamUrl) &&
                    !old.streamUrl.contains("/api/posts/", ignoreCase = true) &&
                    !old.streamUrl.endsWith("/") &&
                    !old.streamUrl.endsWith("/null", ignoreCase = true)
                val newIsPlaceholder = item.streamUrl.contains("/api/posts/", ignoreCase = true) ||
                    CircleFtpApi.isCircleResolveUrl(item.streamUrl) ||
                    item.streamUrl.endsWith("/")

                val preferOldPostId = !old.remotePostId.isNullOrBlank() &&
                    !old.remotePostId.startsWith(CircleFtpDirectLinks.DIR_POST_ID_PREFIX)

                item.copy(
                    id = old.id, // Preserve existing/preloaded primary key to avoid duplicate rows
                    title = if (old.imdbId != null && old.overview != null) old.title else item.title,
                    isFavorite = old.isFavorite,
                    isWatchLater = old.isWatchLater,
                    watchLaterAddedAt = old.watchLaterAddedAt,
                    lastPlayedAt = old.lastPlayedAt,
                    lastPositionMs = old.lastPositionMs,
                    durationMs = old.durationMs,
                    streamUrl = if (oldHasDirectFile && newIsPlaceholder) old.streamUrl else item.streamUrl,
                    remotePostId = if (preferOldPostId) old.remotePostId else (item.remotePostId ?: old.remotePostId),
                    folderUrl = if (preferOldPostId) old.folderUrl else if (!item.remotePostId.isNullOrBlank()) item.folderUrl else old.folderUrl,
                    imdbRating = old.imdbRating ?: item.imdbRating,
                    imdbVotes = old.imdbVotes ?: item.imdbVotes,
                    imdbId = old.imdbId ?: item.imdbId,
                    posterUrl = old.posterUrl ?: item.posterUrl,
                    backdropUrl = old.backdropUrl ?: item.backdropUrl,
                    overview = old.overview ?: item.overview,
                    runtimeMinutes = old.runtimeMinutes ?: item.runtimeMinutes,
                    genres = if (old.imdbId != null && old.primaryGenre != "Uncategorized") old.genres else item.genres,
                    primaryGenre = if (old.imdbId != null && old.primaryGenre != "Uncategorized") old.primaryGenre else item.primaryGenre,
                    language = if (old.imdbId != null && old.language != "Unknown") old.language else item.language,
                    releaseYear = old.releaseYear ?: item.releaseYear,
                    metadataEnriched = old.metadataEnriched || item.metadataEnriched
                )
            } else {
                item
            }
            seenKeys[matchKey] = merged
        }
        return seenKeys.values.distinctBy { it.id }
    }

    private fun buildEpisodeIdRemap(
        rawFresh: List<MediaItemEntity>,
        merged: List<MediaItemEntity>
    ): Map<String, String> {
        val mergedByKey = merged.associateBy { titleMatchKey(it.title, it.mediaType) }
        val map = mutableMapOf<String, String>()
        for (raw in rawFresh) {
            val match = mergedByKey[titleMatchKey(raw.title, raw.mediaType)]
            if (match != null && match.id != raw.id) {
                map[raw.id] = match.id
            }
        }
        return map
    }

    private fun titleMatchKey(title: String, mediaType: MediaType): String =
        "${mediaType.name}|${CircleFtpApi.normalizeMatchKey(title)}"

    private suspend fun refreshServerCountsFromDb(serverId: String) {
        val allForServer = mediaDao.getMediaByServer(serverId)
        serverDao.updateServerCounts(
            serverId = serverId,
            movies = allForServer.count { it.mediaType == MediaType.MOVIE },
            series = allForServer.count { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW },
            syncedAt = System.currentTimeMillis()
        )
    }

    /**
     * Concurrently enriches unenriched items (preloaded + live CircleFTP titles) with official
     * IMDb posters, ratings, and synopses using zero-key IMDb Suggestion + TVMaze + Wikipedia (plus optional OMDb/TMDB).
     */
    suspend fun enrichUnenrichedMedia(
        limit: Int = 60,
        onProgress: (EnrichProgress) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val pending = mediaDao.getUnenrichedMedia(limit)
        if (pending.isEmpty()) {
            onProgress(EnrichProgress(0, 0, "All items already enriched", isFinished = true))
            return@withContext 0
        }

        val sem = Semaphore(4)
        var doneCount = 0
        val lock = Any()

        coroutineScope {
            pending.map { item ->
                async {
                    sem.withPermit {
                        val enriched = enricher.enrich(item, settings)
                        mediaDao.updateItem(enriched)
                        val nowDone = synchronized(lock) { ++doneCount }
                        onProgress(EnrichProgress(nowDone, pending.size, item.title))
                    }
                }
            }.awaitAll()
        }

        onProgress(EnrichProgress(pending.size, pending.size, "Done", isFinished = true))
        pending.size
    }

    suspend fun toggleFavorite(mediaId: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        mediaDao.setFavorite(mediaId, favorite)
    }

    suspend fun toggleWatchLater(mediaId: String, watchLater: Boolean) = withContext(Dispatchers.IO) {
        mediaDao.setWatchLater(mediaId, watchLater, if (watchLater) System.currentTimeMillis() else null)
    }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        mediaDao.clearWatchHistory()
        mediaDao.clearDirectLinkHistoryItems()
    }

    suspend fun savePlaybackProgress(
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        mediaDao.updatePlaybackProgress(mediaId, now, positionMs, durationMs)
        if (!episodeId.isNullOrBlank()) {
            episodeDao.updateEpisodeProgress(episodeId, positionMs, durationMs)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsStore.updateSettings(transform)
    }

    suspend fun resetAndReseedCatalog() = withContext(Dispatchers.IO) {
        mediaDao.clearAllCatalogMedia()
        refreshServerCountsFromDb(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
    }

    companion object {
        private const val AUTO_SYNC_COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 hours
        const val DIRECT_LINK_HISTORY_PREFIX = "dlhist:"
        const val CIRCLE_FTP_NOT_BDIX_ERROR =
            "Error: Circle FTP is not your BDIX server, this app only works for Circle FTP."
    }
}
