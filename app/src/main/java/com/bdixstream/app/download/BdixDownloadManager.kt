package com.bdixstream.app.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Uncapped-speed CircleFTP direct file downloader writing straight into any user-selected
 * phone storage folder (via Android Storage Access Framework `OpenDocumentTree`):
 * - Uses the uncapped `streamingHttpClient` (`readTimeout = 0`, `callTimeout = 0`, zero throttle)
 *   with a 512 KB I/O buffer to saturate full BDIX line speed (100+ MB/s capable).
 * - Automatically resolves CircleFTP API / preloaded stream links and falls back from
 *   `*.circleftp.net` domains to verified `15.1.x.x` direct IPs if DNS fails.
 * - Reports live download speed (bytes/sec) and progress to the UI.
 */
class BdixDownloadManager(
    private val context: Context,
    private val streamingClient: OkHttpClient,
    private val repository: BdixRepository,
    private val ftpProxy: FtpLocalHttpProxy
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    val downloads: StateFlow<List<DownloadTask>> = _downloads.asStateFlow()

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
        val initialTask = DownloadTask(
            id = taskId,
            title = title,
            fileName = initialFileName,
            sourceUrl = rawUrl,
            destinationLabel = destinationLabel.ifBlank { "Selected Folder" },
            status = DownloadStatus.RESOLVING
        )
        _downloads.update { listOf(initialTask) + it }

        val job = scope.launch {
            runDownloadTask(
                taskId = taskId,
                title = title,
                rawUrl = rawUrl,
                treeUri = Uri.parse(treeUriString),
                mediaId = mediaId,
                suggestedFileName = suggestedFileName
            )
        }
        activeJobs[taskId] = job
        job.invokeOnCompletion { activeJobs.remove(taskId) }
        return initialTask
    }

    fun cancelDownload(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) {
            if (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.RESOLVING) {
                it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L)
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

    private suspend fun runDownloadTask(
        taskId: String,
        title: String,
        rawUrl: String,
        treeUri: Uri,
        mediaId: String?,
        suggestedFileName: String?
    ) {
        var createdDocUri: Uri? = null
        try {
            // 1. Resolve preloaded/API link to real direct CircleFTP video file URL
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
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        errorMessage = resolved.diagnosticNote ?: "Could not resolve direct CircleFTP file link"
                    )
                }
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

            // 2. Connect with uncapped streaming client (domain -> direct IP failover)
            var response: okhttp3.Response? = null
            var lastFailure: String? = null
            for (candidate in candidates) {
                try {
                    val req = Request.Builder()
                        .url(candidate)
                        .header("User-Agent", BdixNetworkFactory.USER_AGENT)
                        .header("Accept-Encoding", "identity")
                        .get()
                        .build()
                    val resp = streamingClient.newCall(req).execute()
                    if (resp.isSuccessful && resp.body != null) {
                        response = resp
                        break
                    } else {
                        lastFailure = "HTTP ${resp.code} from server"
                        resp.close()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastFailure = e.message ?: "Connection failed"
                }
            }

            val activeResp = response
            if (activeResp == null) {
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        errorMessage = lastFailure ?: "Unable to connect to CircleFTP server"
                    )
                }
                return
            }

            activeResp.use { resp ->
                val body = resp.body!!
                val totalBytes = body.contentLength()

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

                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.DOWNLOADING,
                        totalBytes = totalBytes,
                        savedUri = targetUri.toString()
                    )
                }

                // 4. Uncapped 512 KB streaming copy loop for maximum BDIX line speed
                val rawOut = context.contentResolver.openOutputStream(targetUri, "w")
                    ?: throw IllegalStateException("Unable to open selected folder for writing")

                BufferedOutputStream(rawOut, IO_BUFFER_BYTES).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(IO_BUFFER_BYTES)
                        var downloaded = 0L
                        var lastUiUpdateMs = System.currentTimeMillis()
                        var bytesAtLastTick = 0L

                        while (scope.isActive) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            out.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastUiUpdateMs
                            if (elapsed >= 350L) {
                                val deltaBytes = downloaded - bytesAtLastTick
                                val speed = if (elapsed > 0L) (deltaBytes * 1000L) / elapsed else 0L
                                bytesAtLastTick = downloaded
                                lastUiUpdateMs = now
                                updateTask(taskId) {
                                    it.copy(
                                        bytesDownloaded = downloaded,
                                        totalBytes = if (totalBytes > 0L) totalBytes else it.totalBytes,
                                        speedBytesPerSec = speed
                                    )
                                }
                            }
                        }
                        out.flush()

                        updateTask(taskId) {
                            it.copy(
                                status = DownloadStatus.COMPLETED,
                                bytesDownloaded = downloaded,
                                totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                                speedBytesPerSec = 0L,
                                savedUri = targetUri.toString()
                            )
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            createdDocUri?.let { uri -> runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } }
            updateTask(taskId) { it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L) }
            throw e
        } catch (e: Throwable) {
            createdDocUri?.let { uri -> runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } }
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = e.message?.take(140) ?: "Download failed"
                )
            }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _downloads.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }

    companion object {
        private const val IO_BUFFER_BYTES = 512 * 1024 // 512 KB uncapped BDIX streaming buffer

        private val ILLEGAL_FILENAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]+""")
        private val KNOWN_VIDEO_EXTS = setOf("mp4", "mkv", "avi", "webm", "mov", "m4v", "ts", "m2ts", "flv", "wmv")

        fun formatTreeUriLabel(uri: Uri): String {
            val raw = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
                ?: uri.lastPathSegment
                ?: uri.toString()
            return when {
                raw.startsWith("primary:") -> {
                    val sub = raw.removePrefix("primary:").trimStart('/')
                    if (sub.isBlank()) "Internal Storage" else "Internal Storage/$sub"
                }
                raw.contains(":") -> raw.replaceFirst(":", "/")
                else -> raw
            }.trimEnd('/')
        }

        fun sanitizeFileName(raw: String): String {
            val cleaned = ILLEGAL_FILENAME_CHARS.replace(raw.trim(), "_")
                .replace(Regex("""\s+"""), " ")
                .trim('.', ' ')
            return cleaned.ifBlank { "Streamer_Video.mp4" }.take(150)
        }

        fun inferFileName(title: String, url: String): String {
            val lastSeg = url.substringBefore('?').substringAfterLast('/')
            val decoded = runCatching { URLDecoder.decode(lastSeg, "UTF-8") }.getOrDefault(lastSeg)
            val ext = decoded.substringAfterLast('.', "").lowercase(Locale.US)
            if (decoded.length >= 5 && ext in KNOWN_VIDEO_EXTS) {
                return decoded
            }
            val safeExt = if (ext in KNOWN_VIDEO_EXTS) ext else "mkv"
            val base = title.trim().ifBlank { "Streamer_Video" }
            return "$base.$safeExt"
        }

        fun inferMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "m2ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            else -> "application/octet-stream"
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
    }
}
