package com.bdixstream.app.data.remote

import com.bdixstream.app.data.model.ExternalTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLDecoder

data class DirectoryEntry(
    val name: String,
    val url: String,
    val isDirectory: Boolean,
    val sizeBytes: Long? = null,
    val isVideo: Boolean = false,
    val isSubtitle: Boolean = false,
    val isAudio: Boolean = false,
    val isImage: Boolean = false,
    val inlinePosterUrl: String? = null,
    val inlineImdbRating: Double? = null
)

/**
 * Parses Apache/Nginx/Caddy/lighttpd HTML autoindexes, h5ai JSON responses,
 * and BDIX media directories, classifying videos, multiple subtitle files, and external audio tracks.
 */
object HttpDirectoryParser {

    private val json = Json { ignoreUnknownKeys = true }

    val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m3u8", "flv", "wmv", "mpg", "mpeg"
    )

    val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "sub")

    val AUDIO_EXTENSIONS = setOf("mka", "ac3", "eac3", "aac", "mp3", "flac", "ogg", "opus", "dts", "wav", "m4a")

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    private val IGNORED_DIRS = setOf(
        "_h5ai", "cgi-bin", "assets", "static", "css", "js", "fonts", "images", "img",
        "icons", "wp-content", "wp-includes", "wp-admin", "thumbnails", "thumbs", "sample",
        "samples", "extras", "featurettes", "trailers", "software", "games", "pc games",
        "games - pc", "games - pc 2", "games - pc 3", "pc game backup", "consoles game",
        "console games", "android apps & games", "android", "apps", "ebooks", "music", "mp3", "songs"
    )

    private val IMDB_REGEX = Regex("""(?i)imdb[:\s]*([0-9]\.[0-9])""")
    private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|GiB|MiB|KiB|G|M|K)\b""", RegexOption.IGNORE_CASE)

    fun parseH5aiJson(jsonBody: String, baseUrl: String): List<DirectoryEntry> {
        val root = runCatching { json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = root["items"]?.jsonArray ?: return emptyList()
        val normalizedBase = BdixNetworkFactory.normalizeMediaUrl(ensureTrailingSlash(baseUrl))
        val baseUri = runCatching { URI(normalizedBase) }.getOrNull() ?: return emptyList()
        val origin = "${baseUri.scheme}://${baseUri.authority}"
        val currentRawPath = (baseUri.rawPath ?: "/").trimEnd('/')

        val entries = mutableListOf<DirectoryEntry>()

        for (element in items) {
            val obj = element as? JsonObject ?: continue
            val href = obj["href"]?.jsonPrimitive?.content?.trim() ?: continue
            if (href.isEmpty() || href.contains("_h5ai", ignoreCase = true)) continue

            val normalizedHref = href.trimEnd('/')
            if (normalizedHref == currentRawPath || normalizedHref.isEmpty()) continue

            val isDir = href.endsWith("/")
            val size = obj["size"]?.jsonPrimitive?.longOrNull
            val resolvedRaw = when {
                href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true) -> href
                href.startsWith("/") -> "$origin$href"
                else -> "${normalizedBase.trimEnd('/')}/$href"
            }
            val resolvedUrl = BdixNetworkFactory.normalizeMediaUrl(resolvedRaw)

            val rawName = decodeSegment(normalizedHref.substringAfterLast('/'))
            if (rawName.isBlank() || rawName == "." || rawName == "..") continue
            if (isDir && rawName.lowercase() in IGNORED_DIRS) continue

            val ext = rawName.substringAfterLast('.', "").lowercase()
            entries += DirectoryEntry(
                name = rawName,
                url = resolvedUrl,
                isDirectory = isDir,
                sizeBytes = size,
                isVideo = !isDir && ext in VIDEO_EXTENSIONS,
                isSubtitle = !isDir && ext in SUBTITLE_EXTENSIONS,
                isAudio = !isDir && ext in AUDIO_EXTENSIONS,
                isImage = !isDir && ext in IMAGE_EXTENSIONS
            )
        }
        return entries.distinctBy { it.url }
    }

    fun parseHtmlListing(html: String, pageUrl: String): List<DirectoryEntry> {
        val normalizedPageUrl = BdixNetworkFactory.normalizeMediaUrl(ensureTrailingSlash(pageUrl))
        val doc = Jsoup.parse(html, normalizedPageUrl)
        val pageUri = runCatching { URI(normalizedPageUrl) }.getOrNull() ?: return emptyList()
        val pagePath = pageUri.rawPath ?: "/"

        val entries = mutableListOf<DirectoryEntry>()
        val seen = mutableSetOf<String>()

        for (anchor in doc.select("a[href]")) {
            val rawHref = anchor.attr("href").trim()
            if (rawHref.isEmpty() ||
                rawHref.startsWith("#") ||
                rawHref.startsWith("javascript:", ignoreCase = true) ||
                rawHref.startsWith("mailto:", ignoreCase = true) ||
                rawHref.startsWith("?")
            ) continue

            val linkText = anchor.text().trim()
            if (linkText.equals("Parent Directory", ignoreCase = true) ||
                linkText == "../" ||
                linkText == ".." ||
                rawHref == "../" ||
                rawHref == "/" ||
                rawHref.contains("_h5ai", ignoreCase = true)
            ) continue

            val rawAbs = anchor.absUrl("href").trim().ifEmpty {
                resolveFallbackUrl(normalizedPageUrl, rawHref)
            }
            val absUrl = BdixNetworkFactory.normalizeMediaUrl(rawAbs)
            if (absUrl.isEmpty() || !seen.add(absUrl)) continue

            val resolvedUri = runCatching { URI(absUrl) }.getOrNull() ?: continue
            val resolvedPath = resolvedUri.rawPath ?: ""
            val lastSegment = decodeSegment(resolvedPath.trimEnd('/').substringAfterLast('/'))
            val ext = lastSegment.substringAfterLast('.', "").lowercase()
            val isVideo = ext in VIDEO_EXTENSIONS
            val isSubtitle = ext in SUBTITLE_EXTENSIONS
            val isAudio = ext in AUDIO_EXTENSIONS
            val isImage = ext in IMAGE_EXTENSIONS

            val sameHost = resolvedUri.host.equals(pageUri.host, ignoreCase = true)
            if (!sameHost && !isVideo && !isSubtitle && !isAudio) continue

            if (sameHost && resolvedPath.length < pagePath.length && pagePath.startsWith(resolvedPath)) continue
            if (sameHost && resolvedPath.trimEnd('/') == pagePath.trimEnd('/')) continue

            val displayName = when {
                lastSegment.isNotBlank() && lastSegment.contains('.') -> lastSegment
                linkText.isNotBlank() -> linkText.trimEnd('/')
                else -> lastSegment
            }
            if (displayName.isBlank()) continue

            val isDirectory = rawHref.endsWith("/") ||
                (!isVideo && !isSubtitle && !isAudio && !isImage && !lastSegment.contains('.'))

            if (isDirectory && displayName.lowercase() in IGNORED_DIRS) continue

            val parentBlock = anchor.parent()
            val poster = anchor.selectFirst("img[src]")?.absUrl("src")?.takeIf { it.isNotBlank() }
                ?: parentBlock?.selectFirst("img[src]")?.absUrl("src")?.takeIf { it.isNotBlank() }
            val parentText = parentBlock?.text().orEmpty()
            val inlineRating = IMDB_REGEX.find(parentText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val sizeBytes = extractApproximateSize(parentText)

            entries += DirectoryEntry(
                name = displayName,
                url = absUrl,
                isDirectory = isDirectory,
                sizeBytes = sizeBytes,
                isVideo = isVideo,
                isSubtitle = isSubtitle,
                isAudio = isAudio,
                isImage = isImage,
                inlinePosterUrl = poster?.let { BdixNetworkFactory.normalizeMediaUrl(it) },
                inlineImdbRating = inlineRating
            )
        }
        return entries
    }

    fun buildExternalSubtitleTrack(fileName: String, url: String): ExternalTrack {
        val ext = fileName.substringAfterLast('.', "srt").lowercase()
        val mime = when (ext) {
            "vtt" -> "text/vtt"
            "ass", "ssa" -> "text/x-ssa"
            else -> "application/x-subrip"
        }
        val lang = inferTrackLanguage(fileName)
        val cleanName = fileName.substringBeforeLast('.').takeLast(32)
        val label = if (lang != "Unknown") "$lang (.$ext) • $cleanName" else "$cleanName (.$ext)"
        return ExternalTrack(label = label, language = lang, url = BdixNetworkFactory.normalizeMediaUrl(url), mimeType = mime)
    }

    fun buildExternalAudioTrack(fileName: String, url: String): ExternalTrack {
        val ext = fileName.substringAfterLast('.', "mka").lowercase()
        val mime = when (ext) {
            "ac3" -> "audio/ac3"
            "eac3" -> "audio/eac3"
            "aac", "m4a" -> "audio/mp4a-latm"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "dts" -> "audio/vnd.dts"
            "wav" -> "audio/wav"
            else -> "audio/x-matroska"
        }
        val lang = inferTrackLanguage(fileName)
        val cleanName = fileName.substringBeforeLast('.').takeLast(32)
        val label = if (lang != "Unknown") "$lang (FTP .$ext)" else "$cleanName (.$ext)"
        return ExternalTrack(label = label, language = lang, url = BdixNetworkFactory.normalizeMediaUrl(url), mimeType = mime)
    }

    fun inferTrackLanguage(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            Regex("""\b(ben|bangla|bengali|bn)\b""").containsMatchIn(lower) -> "Bangla"
            Regex("""\b(hin|hindi|hi)\b""").containsMatchIn(lower) -> "Hindi"
            Regex("""\b(eng|english|en)\b""").containsMatchIn(lower) -> "English"
            Regex("""\b(kor|korean|ko)\b""").containsMatchIn(lower) -> "Korean"
            Regex("""\b(tam|tamil|ta)\b""").containsMatchIn(lower) -> "Tamil"
            Regex("""\b(tel|telugu|te)\b""").containsMatchIn(lower) -> "Telugu"
            Regex("""\b(mal|malayalam|ml)\b""").containsMatchIn(lower) -> "Malayalam"
            Regex("""\b(jpn|jap|japanese|ja)\b""").containsMatchIn(lower) -> "Japanese"
            Regex("""\b(chi|zho|chinese|zh)\b""").containsMatchIn(lower) -> "Chinese"
            Regex("""\b(spa|spanish|es)\b""").containsMatchIn(lower) -> "Spanish"
            Regex("""\b(fre|fra|french|fr)\b""").containsMatchIn(lower) -> "French"
            Regex("""\b(tur|turkish|tr)\b""").containsMatchIn(lower) -> "Turkish"
            Regex("""\b(ara|arabic|ar)\b""").containsMatchIn(lower) -> "Arabic"
            else -> "Unknown"
        }
    }

    fun isDirectoryListingHtml(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("index of /") ||
            lower.contains("<title>index of") ||
            lower.contains("parent directory") ||
            lower.contains("_h5ai") ||
            lower.contains("directory listing for")
    }

    fun isH5aiHtml(html: String): Boolean =
        html.contains("_h5ai", ignoreCase = true) || html.contains("powered by h5ai", ignoreCase = true)

    fun extractHtmlTitle(html: String): String? =
        runCatching { Jsoup.parse(html).title().trim().takeIf { it.isNotBlank() } }.getOrNull()

    private fun resolveFallbackUrl(base: String, href: String): String {
        val origin = BdixNetworkFactory.originOf(base) ?: return href
        return when {
            href.startsWith("http://", true) || href.startsWith("https://", true) -> href
            href.startsWith("//") -> "http:$href"
            href.startsWith("/") -> "$origin$href"
            else -> "${base.trimEnd('/')}/$href"
        }
    }

    private fun decodeSegment(segment: String): String =
        runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)

    private fun ensureTrailingSlash(url: String): String =
        if (url.endsWith("/") || url.contains("?")) url else "$url/"

    private fun extractApproximateSize(text: String): Long? {
        val match = SIZE_REGEX.find(text) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        return when (match.groupValues[2].uppercase()) {
            "GB", "GIB", "G" -> (value * 1024 * 1024 * 1024).toLong()
            "MB", "MIB", "M" -> (value * 1024 * 1024).toLong()
            "KB", "KIB", "K" -> (value * 1024).toLong()
            else -> null
        }
    }
}
