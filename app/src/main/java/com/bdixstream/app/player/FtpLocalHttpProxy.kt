package com.bdixstream.app.player

import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Low-RAM localhost HTTP-to-FTP streaming bridge with HTTP Range (byte-seek) support
 * and NAT-safe passive mode (`isRemoteVerificationEnabled = false`) for Bangladesh BDIX FTP servers.
 */
class FtpLocalHttpProxy {

    private var serverSocket: ServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var workerExecutor: ExecutorService? = null
    private val tokenToFtpUrl = ConcurrentHashMap<String, String>()

    @Volatile
    private var running = false

    @Synchronized
    fun ensureStarted(): Int {
        val current = serverSocket
        if (running && current != null && !current.isClosed) {
            return current.localPort
        }
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        running = true
        acceptExecutor = Executors.newSingleThreadExecutor()
        workerExecutor = Executors.newCachedThreadPool()

        acceptExecutor?.submit {
            while (running && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    workerExecutor?.submit { handleClient(client) }
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }
        return socket.localPort
    }

    fun registerFtpUrl(ftpUrl: String): String {
        val port = ensureStarted()
        // Keep map bounded to avoid memory leaks across long sessions
        if (tokenToFtpUrl.size > 32) {
            tokenToFtpUrl.clear()
        }
        val token = UUID.randomUUID().toString().replace("-", "")
        tokenToFtpUrl[token] = ftpUrl
        return "http://127.0.0.1:$port/stream/$token"
    }

    @Synchronized
    fun stop() {
        running = false
        tokenToFtpUrl.clear()
        runCatching { serverSocket?.close() }
        runCatching { acceptExecutor?.shutdownNow() }
        runCatching { workerExecutor?.shutdownNow() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 0
            runCatching { client.sendBufferSize = 1024 * 1024 }
            runCatching { client.receiveBufferSize = 256 * 1024 }
            runCatching { client.tcpNoDelay = true }
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }

            val token = path.removePrefix("/stream/").substringBefore("?")
            val ftpUrl = tokenToFtpUrl[token]
            val out = client.getOutputStream()
            if (ftpUrl == null) {
                writeSimpleResponse(out, 404, "Not Found")
                return
            }

            streamFromFtp(ftpUrl, method, rangeHeader, out)
        }
    }

    private fun streamFromFtp(
        ftpUrl: String,
        method: String,
        rangeHeader: String?,
        out: OutputStream
    ) {
        val uri = runCatching { URI(ftpUrl) }.getOrNull() ?: run {
            writeSimpleResponse(out, 400, "Bad FTP URL")
            return
        }
        val host = uri.host ?: return
        val port = if (uri.port > 0) uri.port else 21
        val userInfo = uri.rawUserInfo
        val user = userInfo?.substringBefore(":")?.let { URLDecoder.decode(it, "UTF-8") }
            ?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = userInfo?.substringAfter(":", "")?.let { URLDecoder.decode(it, "UTF-8") }
            ?: "streamer@local"
        val remotePath = URLDecoder.decode(uri.rawPath ?: "/", "UTF-8")

        val ftp = FTPClient()
        try {
            ftp.connectTimeout = 10_000
            ftp.defaultTimeout = 30_000
            ftp.bufferSize = 512 * 1024
            ftp.setReceiveBufferSize(1024 * 1024)
            ftp.controlEncoding = "UTF-8"
            // Critical for NAT'd Bangladesh BDIX FTP servers whose PASV response differs from public/ISP IP
            ftp.isRemoteVerificationEnabled = false
            ftp.connect(host, port)
            if (!ftp.login(user, pass)) {
                writeSimpleResponse(out, 401, "FTP Auth Failed")
                return
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)

            val fileSize = resolveFtpFileSize(ftp, remotePath)

            var startByte = 0L
            var endByte = if (fileSize > 0) fileSize - 1 else -1L
            var isPartial = false

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
                val bounds = spec.split("-")
                val reqStart = bounds.getOrNull(0)?.toLongOrNull()
                val reqEnd = bounds.getOrNull(1)?.toLongOrNull()
                if (reqStart != null) {
                    startByte = reqStart.coerceAtLeast(0L)
                    if (reqEnd != null && reqEnd >= startByte) {
                        endByte = if (fileSize > 0) minOf(reqEnd, fileSize - 1) else reqEnd
                    }
                    isPartial = fileSize > 0
                }
            }

            val contentType = guessMimeType(remotePath)
            val headers = StringBuilder()
            if (isPartial && fileSize > 0) {
                val contentLength = (endByte - startByte + 1).coerceAtLeast(0L)
                headers.append("HTTP/1.1 206 Partial Content\r\n")
                headers.append("Content-Range: bytes $startByte-$endByte/$fileSize\r\n")
                headers.append("Content-Length: $contentLength\r\n")
            } else {
                headers.append("HTTP/1.1 200 OK\r\n")
                if (fileSize > 0) headers.append("Content-Length: $fileSize\r\n")
            }
            headers.append("Content-Type: $contentType\r\n")
            headers.append("Accept-Ranges: bytes\r\n")
            headers.append("Connection: close\r\n\r\n")

            out.write(headers.toString().toByteArray(Charsets.UTF_8))
            out.flush()

            if (method.equals("HEAD", ignoreCase = true)) return

            if (startByte > 0 && isPartial) {
                ftp.restartOffset = startByte
            }
            val input = ftp.retrieveFileStream(remotePath) ?: return
            input.use { stream ->
                val buffer = ByteArray(256 * 1024)
                var remaining = if (isPartial && endByte >= startByte) endByte - startByte + 1 else Long.MAX_VALUE
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = stream.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
                out.flush()
            }
            runCatching { ftp.completePendingCommand() }
        } catch (_: Exception) {
            // Client disconnected during seek/close
        } finally {
            runCatching { if (ftp.isConnected) ftp.disconnect() }
        }
    }

    private fun resolveFtpFileSize(ftp: FTPClient, remotePath: String): Long {
        runCatching { ftp.getSize(remotePath)?.toLongOrNull() }.getOrNull()?.takeIf { it > 0 }?.let { return it }
        runCatching { ftp.mlistFile(remotePath)?.size }.getOrNull()?.takeIf { it > 0 }?.let { return it }
        val parentDir = remotePath.substringBeforeLast('/', "/")
        val fileName = remotePath.substringAfterLast('/')
        return runCatching {
            ftp.listFiles(parentDir).firstOrNull { it.name == fileName }?.size
        }.getOrNull()?.takeIf { it > 0 } ?: -1L
    }

    private fun writeSimpleResponse(out: OutputStream, status: Int, message: String) {
        runCatching {
            val resp = "HTTP/1.1 $status $message\r\nContent-Length: ${message.length}\r\nConnection: close\r\n\r\n$message"
            out.write(resp.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    private fun guessMimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        else -> "video/*"
    }
}
