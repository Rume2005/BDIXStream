package com.bdixstream.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import com.bdixstream.app.MainActivity
import com.bdixstream.app.data.model.DownloadStatus
import com.bdixstream.app.data.model.DownloadTask
import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.data.remote.CircleFtpApi
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.player.FtpLocalHttpProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Max-speed stabilized CircleFTP direct file downloader writing straight into any user-selected
 * phone storage folder (via Android Storage Access Framework `OpenDocumentTree`):
 * - **4-Connection Parallel Segmented Engine:** Probes `Range: bytes=0-0` and launches 4 concurrent
 *   HTTP/1.1 Range streams with an ordered 2 MB sliding-window buffer + 2 MB SAF output buffer,
 *   eliminating single-TCP-flow speed drops and keeping downloads pinned at maximum line speed.
 * - **Decoupled Single-Stream Fallback:** When the server does not support byte ranges (or for small
 *   files / local FTP proxy), decouples TCP reads from flash writes via a bounded 8-buffer pipeline.
 * - **Guaranteed Cancel Cleanup:** Cancelling midway immediately aborts all active HTTP sockets,
 *   closes the SAF file descriptor, and deletes the partial file from phone storage.
 * - **Clickable Progress Notifications:** Pressing any download notification redirects automatically
 *   to the **Downloads** section inside the **Me** tab.
 */
class BdixDownloadManager(
    private val context: Context,
    private val streamingClient: OkHttpClient,
    private val repository: BdixRepository,
    private val ftpProxy: FtpLocalHttpProxy
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, MutableSet<Call>>()
    private val activeDocUris = ConcurrentHashMap<String, Uri>()
    private val cancelledTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val notificationManager: NotificationManager? = runCatching {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    }.getOrNull()

    private val _downloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    val downloads: StateFlow<List<DownloadTask>> = _downloads.asStateFlow()

    init {
        ensureNotificationChannel()
    }

    fun enqueueDownload(
        title: String,
        rawUrl: String,
        treeUriString: String,
        destinationLabel: String,
        mediaId: String? = null,
        suggestedFileName: String? = null
    ): DownloadTask {
        val taskId = UUID.randomUUID().toString()
        val initialFileName = sanitizeFileName(
            suggestedFileName?.takeIf { it.isNotBlank() } ?: inferFileName(title, rawUrl)
        )
        val destLabel = destinationLabel.ifBlank { "Selected Folder" }
        val initialTask = DownloadTask(
            id = taskId,
            title = title,
            fileName = initialFileName,
            sourceUrl = rawUrl,
            destinationLabel = destLabel,
            status = DownloadStatus.RESOLVING
        )
        _downloads.update { listOf(initialTask) + it }
        postProgressNotification(
            taskId = taskId,
            title = title,
            contentText = "Connecting to CircleFTP...",
            progressPct = 0,
            indeterminate = true
        )

        val job = scope.launch {
            runDownloadTask(
                taskId = taskId,
                title = title,
                rawUrl = rawUrl,
                treeUri = Uri.parse(treeUriString),
                destinationLabel = destLabel,
                mediaId = mediaId,
                suggestedFileName = suggestedFileName
            )
        }
        activeJobs[taskId] = job
        job.invokeOnCompletion {
            activeJobs.remove(taskId)
            activeCalls.remove(taskId)
        }
        return initialTask
    }

    /**
     * Immediately aborts all active TCP streams for [taskId], closes the coroutine, cancels the
     * notification, and deletes any partially written file from phone storage.
     */
    fun cancelDownload(taskId: String) {
        cancelledTaskIds.add(taskId)
        activeCalls.remove(taskId)?.toList()?.forEach { call ->
            runCatching { call.cancel() }
        }
        val runningJob = activeJobs.remove(taskId)
        runningJob?.cancel()
        cancelNotification(taskId)

        // If the coroutine already ended before seeing cancellation, still guarantee storage cleanup
        if (runningJob == null || runningJob.isCompleted) {
            val orphanUri = activeDocUris.remove(taskId)
            if (orphanUri != null) {
                scope.launch(NonCancellable) { deletePartialDocument(orphanUri) }
            }
        }

        updateTask(taskId) {
            if (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.RESOLVING) {
                it.copy(
                    status = DownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    savedUri = null
                )
            } else it
        }
    }

    fun removeTask(taskId: String) {
        cancelDownload(taskId)
        _downloads.update { list -> list.filterNot { it.id == taskId } }
    }

    fun clearFinished() {
        _downloads.update { list ->
            list.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.RESOLVING }
        }
    }

    private fun registerCall(taskId: String, call: Call) {
        if (cancelledTaskIds.contains(taskId)) {
            runCatching { call.cancel() }
            throw CancellationException("Download cancelled")
        }
        val set = activeCalls.computeIfAbsent(taskId) {
            Collections.newSetFromMap(ConcurrentHashMap<Call, Boolean>())
        }
        set.add(call)
    }

    private fun unregisterCall(taskId: String, call: Call) {
        activeCalls[taskId]?.remove(call)
    }

    private data class ProbeResult(
        val activeUrl: String,
        val totalBytes: Long,
        val supportsRange: Boolean
    )

    private fun probeCandidates(taskId: String, candidates: List<String>): Pair<ProbeResult?, String?> {
        var lastFailure: String? = null
        for (candidate in candidates) {
            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")
            // 1. Lightweight Range 0-0 GET probe verifies live reachability, Content-Length, and Range support in 1 RTT
            try {
                val rangeReq = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", BdixNetworkFactory.USER_AGENT)
                    .header("Accept-Encoding", "identity")
                    .header("Connection", "keep-alive")
                    .header("Range", "bytes=0-0")
                    .get()
                    .build()
                val call = streamingClient.newCall(rangeReq)
                registerCall(taskId, call)
                try {
                    call.execute().use { resp ->
                        if (resp.code == 206) {
                            val total = parseContentRangeTotalBytes(resp.header("Content-Range"))
                            if (total > 0L) {
                                return ProbeResult(candidate, total, supportsRange = true) to null
                            }
                        } else if (resp.isSuccessful) {
                            val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                            val total = resp.body?.contentLength() ?: -1L
                            val canRange = acceptRanges.contains("bytes", ignoreCase = true) && total > 0L
                            return ProbeResult(candidate, total, supportsRange = canRange) to null
                        } else {
                            lastFailure = "HTTP ${resp.code} from server"
                        }
                    }
                } finally {
                    unregisterCall(taskId, call)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")
                lastFailure = e.message ?: BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
            }
        }
        return null to lastFailure
    }

    private suspend fun runDownloadTask(
        taskId: String,
        title: String,
        rawUrl: String,
        treeUri: Uri,
        destinationLabel: String,
        mediaId: String?,
        suggestedFileName: String?
    ) {
        var createdDocUri: Uri? = null
        var completedSuccessfully = false
        try {
            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")

            // 1. Resolve API link to real direct CircleFTP video file URL
            var inputUrl = rawUrl
            if (!mediaId.isNullOrBlank() &&
                (CircleFtpApi.isCircleResolveUrl(inputUrl) || inputUrl.contains("/api/posts/", ignoreCase = true))
            ) {
                val hydrated = runCatching { repository.ensureRealTimeDetailsLoaded(mediaId) }.getOrNull()
                if (hydrated != null &&
                    !CircleFtpApi.isCircleResolveUrl(hydrated.streamUrl) &&
                    !hydrated.streamUrl.contains("/api/posts/", ignoreCase = true)
                ) {
                    inputUrl = hydrated.streamUrl
                }
            }

            val resolved = repository.resolvePlayableStream(inputUrl)
            val primaryUrl = if (resolved.playableUrl.startsWith("ftp://", ignoreCase = true)) {
                ftpProxy.registerFtpUrl(resolved.playableUrl)
            } else {
                BdixNetworkFactory.normalizeMediaUrl(resolved.playableUrl)
            }

            if (primaryUrl.endsWith("/") ||
                primaryUrl.contains("/api/posts/", ignoreCase = true) ||
                CircleFtpApi.isCircleResolveUrl(primaryUrl)
            ) {
                val errMsg = resolved.diagnosticNote ?: BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                updateTask(taskId) {
                    it.copy(status = DownloadStatus.FAILED, errorMessage = errMsg, savedUri = null)
                }
                postTerminalNotification(taskId, "Download failed: $title", errMsg, success = false)
                return
            }

            val finalFileName = sanitizeFileName(
                suggestedFileName?.takeIf { it.contains('.') } ?: inferFileName(title, resolved.playableUrl)
            )
            val mimeType = inferMimeType(finalFileName)
            updateTask(taskId) { it.copy(fileName = finalFileName, sourceUrl = primaryUrl) }

            val candidates = buildList {
                add(primaryUrl)
                resolved.fallbackUrl?.let { fb ->
                    val norm = if (fb.startsWith("ftp://", ignoreCase = true)) ftpProxy.registerFtpUrl(fb)
                    else BdixNetworkFactory.normalizeMediaUrl(fb)
                    add(norm)
                }
                CircleFtpApi.toDirectIpUrl(primaryUrl)?.let { add(it) }
            }.distinct()

            // 2. Probe working endpoint + Range support for parallel max-speed download
            val (probe, lastFailure) = probeCandidates(taskId, candidates)
            if (probe == null) {
                val errMsg = lastFailure ?: BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                updateTask(taskId) {
                    it.copy(status = DownloadStatus.FAILED, errorMessage = errMsg, savedUri = null)
                }
                postTerminalNotification(taskId, "Download failed: $title", errMsg, success = false)
                return
            }

            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")

            // 3. Create output document directly in the user-selected SAF folder
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            createdDocUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                finalFileName
            )
            val targetUri = createdDocUri
                ?: throw IllegalStateException("Could not create file in selected folder. Re-select download folder.")
            activeDocUris[taskId] = targetUri

            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")

            val totalBytes = probe.totalBytes
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.DOWNLOADING,
                    totalBytes = totalBytes,
                    savedUri = targetUri.toString()
                )
            }
            postProgressNotification(
                taskId = taskId,
                title = title,
                contentText = if (totalBytes > 0L) "Starting • ${formatSize(totalBytes)}" else "Downloading...",
                progressPct = 0,
                indeterminate = totalBytes <= 0L
            )

            // 4. Open SAF OutputStream inside a strict `.use` block so it is ALWAYS closed BEFORE any cancel cleanup
            val isLocalProxy = probe.activeUrl.contains("127.0.0.1") || probe.activeUrl.contains("localhost")
            val useParallelSegmented = probe.supportsRange && !isLocalProxy && totalBytes >= PARALLEL_MIN_FILE_BYTES
            val rawOut = context.contentResolver.openOutputStream(targetUri, "w")
                ?: throw IllegalStateException("Unable to open selected folder for writing")

            val finalDownloadedBytes: Long = BufferedOutputStream(rawOut, OUTPUT_BUFFER_BYTES).use { bufferedOut ->
                if (useParallelSegmented) {
                    downloadParallelSegmented(
                        taskId = taskId,
                        title = title,
                        url = probe.activeUrl,
                        totalBytes = totalBytes,
                        output = bufferedOut
                    )
                } else {
                    downloadSingleDecoupled(
                        taskId = taskId,
                        title = title,
                        url = probe.activeUrl,
                        knownTotalBytes = totalBytes,
                        output = bufferedOut
                    )
                }
            }

            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")

            completedSuccessfully = true
            activeDocUris.remove(taskId)
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    bytesDownloaded = finalDownloadedBytes,
                    totalBytes = if (totalBytes > 0L) totalBytes else finalDownloadedBytes,
                    speedBytesPerSec = 0L,
                    savedUri = targetUri.toString()
                )
            }
            postTerminalNotification(
                taskId = taskId,
                title = "Downloaded: $title",
                contentText = "Saved to $destinationLabel • ${formatSize(finalDownloadedBytes)}",
                success = true
            )
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val uriToDelete = activeDocUris.remove(taskId) ?: createdDocUri
                deletePartialDocument(uriToDelete)
            }
            cancelNotification(taskId)
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    savedUri = null
                )
            }
            throw e
        } catch (e: Throwable) {
            if (cancelledTaskIds.contains(taskId)) {
                withContext(NonCancellable) {
                    val uriToDelete = activeDocUris.remove(taskId) ?: createdDocUri
                    deletePartialDocument(uriToDelete)
                }
                cancelNotification(taskId)
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.CANCELLED,
                        speedBytesPerSec = 0L,
                        savedUri = null
                    )
                }
            } else {
                withContext(NonCancellable) {
                    val uriToDelete = activeDocUris.remove(taskId) ?: createdDocUri
                    deletePartialDocument(uriToDelete)
                }
                val errMsg = e.message?.take(140) ?: "Download failed"
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = errMsg,
                        savedUri = null
                    )
                }
                postTerminalNotification(taskId, "Download failed: $title", errMsg, success = false)
            }
        } finally {
            cancelledTaskIds.remove(taskId)
            if (!completedSuccessfully) {
                val remaining = activeDocUris.remove(taskId) ?: createdDocUri
                if (remaining != null) {
                    withContext(NonCancellable) { deletePartialDocument(remaining) }
                }
            }
        }
    }

    /**
     * 4-connection parallel HTTP Range sliding-window engine:
     * - Eliminates single-TCP-stream BDIX speed sawtooth fluctuations by saturating the link across
     *   4 concurrent HTTP/1.1 keep-alive connections.
     * - Writes chunks strictly in order straight into the user's SAF file with bounded RAM (~12 MB max)
     *   and zero temporary disk duplication.
     */
    private suspend fun downloadParallelSegmented(
        taskId: String,
        title: String,
        url: String,
        totalBytes: Long,
        output: OutputStream
    ): Long = coroutineScope {
        val totalChunks = ((totalBytes + PARALLEL_CHUNK_BYTES - 1L) / PARALLEL_CHUNK_BYTES).toInt()
        val nextChunkToFetch = AtomicInteger(0)
        val totalBytesRead = AtomicLong(0L)
        val readyChunks = ConcurrentHashMap<Int, ByteArray>()
        val chunkReadySignal = Channel<Unit>(Channel.CONFLATED)
        val windowPermits = Semaphore(MAX_IN_FLIGHT_CHUNKS)

        // Dedicated smooth-speed progress monitor running every 600ms
        val monitorJob = launch(Dispatchers.IO) {
            var lastTimeMs = System.currentTimeMillis()
            var lastBytes = 0L
            var smoothedSpeed = 0L
            while (isActive) {
                kotlinx.coroutines.delay(650L)
                val now = System.currentTimeMillis()
                val readNow = totalBytesRead.get().coerceAtMost(totalBytes)
                val elapsed = (now - lastTimeMs).coerceAtLeast(1L)
                val delta = (readNow - lastBytes).coerceAtLeast(0L)
                val instantSpeed = (delta * 1000L) / elapsed
                smoothedSpeed = computeSmoothedSpeed(smoothedSpeed, instantSpeed)
                lastTimeMs = now
                lastBytes = readNow
                publishProgress(taskId, title, readNow, totalBytes, smoothedSpeed)
            }
        }

        // Ordered SAF file writer draining ready chunks 0, 1, 2, ... sequentially
        val writerJob = async(Dispatchers.IO) {
            var written = 0L
            for (chunkIdx in 0 until totalChunks) {
                var data = readyChunks.remove(chunkIdx)
                while (data == null) {
                    if (!isActive || cancelledTaskIds.contains(taskId)) {
                        throw CancellationException("Download cancelled")
                    }
                    chunkReadySignal.receive()
                    data = readyChunks.remove(chunkIdx)
                }
                output.write(data)
                written += data.size
                windowPermits.release()
            }
            output.flush()
            written
        }

        // Launch 4 concurrent HTTP Range workers
        val workerCount = minOf(PARALLEL_CONNECTIONS, totalChunks)
        val workers = (0 until workerCount).map {
            async(Dispatchers.IO) {
                while (isActive && !cancelledTaskIds.contains(taskId)) {
                    windowPermits.acquire()
                    val chunkIdx = nextChunkToFetch.getAndIncrement()
                    if (chunkIdx >= totalChunks) {
                        windowPermits.release()
                        break
                    }
                    val startByte = chunkIdx.toLong() * PARALLEL_CHUNK_BYTES
                    val endByte = minOf(startByte + PARALLEL_CHUNK_BYTES - 1L, totalBytes - 1L)
                    val expectedLen = (endByte - startByte + 1L).toInt()
                    try {
                        val bytes = fetchRangeChunkWithRetry(
                            taskId = taskId,
                            url = url,
                            startByte = startByte,
                            endByte = endByte,
                            expectedLen = expectedLen,
                            progressCounter = totalBytesRead
                        )
                        readyChunks[chunkIdx] = bytes
                        chunkReadySignal.trySend(Unit)
                    } catch (t: Throwable) {
                        windowPermits.release()
                        throw t
                    }
                }
            }
        }

        try {
            workers.awaitAll()
            val bytesWritten = writerJob.await()
            bytesWritten
        } finally {
            monitorJob.cancel()
            chunkReadySignal.close()
            readyChunks.clear()
        }
    }

    private fun fetchRangeChunkWithRetry(
        taskId: String,
        url: String,
        startByte: Long,
        endByte: Long,
        expectedLen: Int,
        progressCounter: AtomicLong
    ): ByteArray {
        var lastErr: Throwable? = null
        for (attempt in 1..3) {
            if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")
            var countedForAttempt = 0L
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", BdixNetworkFactory.USER_AGENT)
                    .header("Accept-Encoding", "identity")
                    .header("Connection", "keep-alive")
                    .header("Range", "bytes=$startByte-$endByte")
                    .get()
                    .build()
                val call = streamingClient.newCall(req)
                registerCall(taskId, call)
                try {
                    call.execute().use { resp ->
                        if (resp.code != 206 && !resp.isSuccessful) {
                            throw IOException("HTTP ${resp.code} on byte range $startByte-$endByte")
                        }
                        val body = resp.body ?: throw IOException("Empty chunk body")
                        val baos = ByteArrayOutputStream(expectedLen)
                        val tmp = ByteArray(SOCKET_READ_CHUNK_BYTES)
                        body.byteStream().use { input ->
                            while (true) {
                                if (cancelledTaskIds.contains(taskId)) {
                                    throw CancellationException("Download cancelled")
                                }
                                val n = input.read(tmp)
                                if (n < 0) break
                                if (n == 0) continue
                                baos.write(tmp, 0, n)
                                countedForAttempt += n
                                progressCounter.addAndGet(n.toLong())
                            }
                        }
                        val result = baos.toByteArray()
                        if (result.size != expectedLen) {
                            throw IOException("Short read on range $startByte-$endByte: got ${result.size}, expected $expectedLen")
                        }
                        return result
                    }
                } finally {
                    unregisterCall(taskId, call)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (cancelledTaskIds.contains(taskId)) throw CancellationException("Download cancelled")
                if (countedForAttempt > 0L) {
                    progressCounter.addAndGet(-countedForAttempt)
                }
                lastErr = t
                if (attempt < 3) {
                    runCatching { Thread.sleep(250L * attempt) }
                }
            }
        }
        throw lastErr ?: IOException("Failed to fetch range $startByte-$endByte")
    }

    /**
     * Decoupled single-stream pipeline fallback for servers without byte-range support or small files:
     * Network reader pushes 512 KB chunks into a bounded 8-slot channel so flash writes never stall TCP reads.
     */
    private suspend fun downloadSingleDecoupled(
        taskId: String,
        title: String,
        url: String,
        knownTotalBytes: Long,
        output: OutputStream
    ): Long = coroutineScope {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BdixNetworkFactory.USER_AGENT)
            .header("Accept-Encoding", "identity")
            .header("Connection", "keep-alive")
            .get()
            .build()
        val call = streamingClient.newCall(req)
        registerCall(taskId, call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) {
                    throw IOException("HTTP ${resp.code} from server")
                }
                val body = resp.body!!
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: knownTotalBytes
                val pipe = Channel<ByteArray>(capacity = 8)
                val totalRead = AtomicLong(0L)

                val monitorJob = launch(Dispatchers.IO) {
                    var lastTimeMs = System.currentTimeMillis()
                    var lastBytes = 0L
                    var smoothedSpeed = 0L
                    while (isActive) {
                        kotlinx.coroutines.delay(650L)
                        val now = System.currentTimeMillis()
                        val readNow = totalRead.get()
                        val elapsed = (now - lastTimeMs).coerceAtLeast(1L)
                        val delta = (readNow - lastBytes).coerceAtLeast(0L)
                        val instantSpeed = (delta * 1000L) / elapsed
                        smoothedSpeed = computeSmoothedSpeed(smoothedSpeed, instantSpeed)
                        lastTimeMs = now
                        lastBytes = readNow
                        publishProgress(taskId, title, readNow, totalBytes, smoothedSpeed)
                    }
                }

                val writerJob = async(Dispatchers.IO) {
                    var written = 0L
                    for (chunk in pipe) {
                        output.write(chunk)
                        written += chunk.size
                    }
                    output.flush()
                    written
                }

                try {
                    body.byteStream().use { input ->
                        val tmp = ByteArray(SOCKET_READ_CHUNK_BYTES)
                        while (isActive && !cancelledTaskIds.contains(taskId)) {
                            val n = input.read(tmp)
                            if (n < 0) break
                            if (n == 0) continue
                            totalRead.addAndGet(n.toLong())
                            pipe.send(tmp.copyOf(n))
                        }
                    }
                    pipe.close()
                    writerJob.await()
                } catch (t: Throwable) {
                    pipe.close(t)
                    throw t
                } finally {
                    monitorJob.cancel()
                }
            }
        } finally {
            unregisterCall(taskId, call)
        }
    }

    private fun publishProgress(
        taskId: String,
        title: String,
        downloaded: Long,
        totalBytes: Long,
        smoothedSpeed: Long
    ) {
        if (cancelledTaskIds.contains(taskId)) return
        updateTask(taskId) {
            it.copy(
                bytesDownloaded = downloaded,
                totalBytes = if (totalBytes > 0L) totalBytes else it.totalBytes,
                speedBytesPerSec = smoothedSpeed
            )
        }
        val pct = if (totalBytes > 0L) {
            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else 0
        val summary = if (totalBytes > 0L) {
            "${formatSpeed(smoothedSpeed)} • ${formatSize(downloaded)} / ${formatSize(totalBytes)} ($pct%)"
        } else {
            "${formatSpeed(smoothedSpeed)} • ${formatSize(downloaded)}"
        }
        postProgressNotification(
            taskId = taskId,
            title = title,
            contentText = summary,
            progressPct = pct,
            indeterminate = totalBytes <= 0L
        )
    }

    /**
     * Reliably deletes a partially written SAF document after its OutputStream has been closed.
     */
    private fun deletePartialDocument(uri: Uri?) {
        if (uri == null) return
        val deletedByDocs = runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
        if (!deletedByDocs) {
            runCatching {
                context.contentResolver.delete(uri, null, null)
            }
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Downloads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live download progress for CircleFTP files"
                    setShowBadge(false)
                }
                notificationManager?.createNotificationChannel(channel)
            }
        }
    }

    private fun createDownloadsPendingIntent(taskId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(context, notificationIdFor(taskId), intent, flags)
    }

    private fun notificationIdFor(taskId: String): Int =
        (taskId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1001)

    private fun postProgressNotification(
        taskId: String,
        title: String,
        contentText: String,
        progressPct: Int,
        indeterminate: Boolean
    ) {
        if (cancelledTaskIds.contains(taskId)) return
        runCatching {
            val nm = notificationManager ?: return
            val notif = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(contentText)
                .setSubText("Streamer Download")
                .setContentIntent(createDownloadsPendingIntent(taskId))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(100, progressPct.coerceIn(0, 100), indeterminate)
                .build()
            nm.notify(notificationIdFor(taskId), notif)
        }
    }

    private fun postTerminalNotification(
        taskId: String,
        title: String,
        contentText: String,
        success: Boolean
    ) {
        runCatching {
            val nm = notificationManager ?: return
            val icon = if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error
            val notif = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(contentText)
                .setSubText("Streamer Download")
                .setContentIntent(createDownloadsPendingIntent(taskId))
                .setOngoing(false)
                .setAutoCancel(true)
                .setProgress(0, 0, false)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(notificationIdFor(taskId), notif)
        }
    }

    private fun cancelNotification(taskId: String) {
        runCatching { notificationManager?.cancel(notificationIdFor(taskId)) }
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _downloads.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "com.bdixstream.app.EXTRA_OPEN_DOWNLOADS"

        private const val NOTIFICATION_CHANNEL_ID = "streamer_downloads"
        private const val PARALLEL_CONNECTIONS = 4
        private const val PARALLEL_CHUNK_BYTES = 2 * 1024 * 1024L      // 2 MB per parallel Range request
        private const val PARALLEL_MIN_FILE_BYTES = 4 * 1024 * 1024L   // Parallel engine for files >= 4 MB
        private const val MAX_IN_FLIGHT_CHUNKS = 6                     // Max ~12 MB RAM in sliding window
        private const val SOCKET_READ_CHUNK_BYTES = 512 * 1024         // 512 KB TCP read chunks
        private const val OUTPUT_BUFFER_BYTES = 2 * 1024 * 1024        // 2 MB buffered SAF file writer

        private val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+\d+-\d+/(\d+)""", RegexOption.IGNORE_CASE)

        fun parseContentRangeTotalBytes(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            return CONTENT_RANGE_TOTAL_REGEX.find(header)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: -1L
        }

        /**
         * Exponentially smooths download throughput (70% prior sustained + 30% latest sample)
         * so brief TCP ACK jitter never causes erratic speed display swings.
         */
        fun computeSmoothedSpeed(previousSpeed: Long, instantSpeed: Long): Long {
            if (instantSpeed <= 0L) return previousSpeed
            if (previousSpeed <= 0L) return instantSpeed
            return ((previousSpeed * 7L) + (instantSpeed * 3L)) / 10L
        }

        fun sanitizeFileName(name: String): String {
            val cleaned = name.trim()
                .replace(Regex("""[\\/:*?"<>|]+"""), "_")
                .replace(Regex("""\s+"""), " ")
                .trim(' ', '.')
            return cleaned.ifBlank { "streamer_video.mp4" }
        }

        fun inferFileName(title: String, url: String): String {
            val pathPart = url.substringBefore('?').substringBefore('#')
            val rawLast = pathPart.substringAfterLast('/', "")
            val decoded = runCatching { URLDecoder.decode(rawLast, "UTF-8") }.getOrDefault(rawLast)
            if (decoded.contains('.') && decoded.length <= 180) {
                return sanitizeFileName(decoded)
            }
            return sanitizeFileName("${title.ifBlank { "video" }}.mp4")
        }

        fun inferMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                "mov" -> "video/quicktime"
                "ts", "m2ts" -> "video/mp2t"
                "flv" -> "video/x-flv"
                "srt" -> "application/x-subrip"
                else -> "application/octet-stream"
            }
        }

        fun formatTreeUriLabel(uri: Uri): String {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
            val cleaned = docId.substringAfter(':', docId).trim('/')
            return if (cleaned.isNotBlank()) "Internal Storage/$cleaned" else "Selected Folder"
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return "0 KB/s"
            val mb = bytesPerSec / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB/s", mb)
            } else {
                String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
            }
        }

        fun formatSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
            val mb = bytes / (1024.0 * 1024.0)
            if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
            return String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }
}
