package com.bdixstream.app.data.remote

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
    val isImage: Boolean = false,
    val inlinePosterUrl: String? = null,
    val inlineImdbRating: Double? = null
)

/**
 * Parses Apache/Nginx/Caddy/lighttpd HTML autoindexes, h5ai JSON responses,
 * and generic BDIX PHP/HTML media portal listings.
 */
object HttpDirectoryParser {

    private val json = Json { ignoreUnknownKeys = true }

    val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m3u8", "flv", "wmv", "mpg", "mpeg"
    )

    val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "sub")

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    private val IGNORED_DIRS = setOf(
        "_h5ai", "cgi-bin", "assets", "static", "css", "js", "fonts", "images", "img",
        "icons", "wp-content", "wp-includes", "wp-admin", "thumbnails", "thumbs", "sample",
        "samples", "extras", "featurettes", "trailers", "software", "games", "pc games",
        "android", "apps", "ebooks", "music", "mp3", "audio", "songs"
    )

    private val IMDB_REGEX = Regex("""(?i)imdb[:\s]*([0-9]\.[0-9])""")

    /**
     * Parses h5ai POST API JSON response: {"items": [{"href": "/...", "size": 123, "time": ...}]}
     */
    fun parseH5aiJson(jsonBody: String, baseUrl: String): List<DirectoryEntry> {
        val root = runCatching { json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = root["items"]?.jsonArray ?: return emptyList()
        val baseUri = runCatching { URI(ensureTrailingSlash(baseUrl)) }.getOrNull() ?: return emptyList()
        val origin = "${baseUri.scheme}://${baseUri.authority}"

        val entries = mutableListOf<DirectoryEntry>()
        val currentPathNormalized = baseUri.path?.trimEnd('/') ?: ""

        for (element in items) {
            val obj = element as? JsonObject ?: continue
            val href = obj["href"]?.jsonPrimitive?.content ?: continue
            val normalizedHref = href.trimEnd('/')
            if (normalizedHref == currentPathNormalized || normalizedHref.isEmpty()) continue
            if (href.contains("_h5ai", ignoreCase = true)) continue

            val isDir = href.endsWith("/")
            val size = obj["size"]?.jsonPrimitive?.longOrNull
            val resolvedUrl = if (href.startsWith("http://") || href.startsWith("https://")) {
                href
            } else {
                origin + (if (href.startsWith("/")) href else "/$href")
            }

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
                isImage = !isDir && ext in IMAGE_EXTENSIONS
            )
        }
        return entries.distinctBy { it.url }
    }

    /**
     * Parses Apache/Nginx/h5ai HTML directory listings and BDIX media portal pages.
     */
    fun parseHtmlListing(html: String, pageUrl: String): List<DirectoryEntry> {
        val normalizedPageUrl = ensureTrailingSlash(pageUrl)
        val doc = Jsoup.parse(html, normalizedPageUrl)
        val pageUri = runCatching { URI(normalizedPageUrl) }.getOrNull() ?: return emptyList()
        val pagePath = pageUri.path ?: "/"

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

            val absUrl = anchor.absUrl("href").trim()
            if (absUrl.isEmpty() || !seen.add(absUrl)) continue

            val resolvedUri = runCatching { URI(absUrl) }.getOrNull() ?: continue
            // Keep crawl confined to same host (or direct file links on same domain)
            if (!resolvedUri.host.equals(pageUri.host, ignoreCase = true)) continue

            val resolvedPath = resolvedUri.path ?: ""
            // Skip links that go upward above current directory in autoindex
            if (resolvedPath.length < pagePath.length && pagePath.startsWith(resolvedPath)) continue
            if (resolvedPath.trimEnd('/') == pagePath.trimEnd('/')) continue

            val lastSegment = decodeSegment(resolvedPath.trimEnd('/').substringAfterLast('/'))
            val displayName = when {
                lastSegment.isNotBlank() && lastSegment.contains('.') -> lastSegment
                linkText.isNotBlank() -> linkText.trimEnd('/')
                else -> lastSegment
            }
            if (displayName.isBlank()) continue

            val ext = lastSegment.substringAfterLast('.', "").lowercase()
            val isVideo = ext in VIDEO_EXTENSIONS
            val isSubtitle = ext in SUBTITLE_EXTENSIONS
            val isImage = ext in IMAGE_EXTENSIONS
            val isDirectory = rawHref.endsWith("/") ||
                (!isVideo && !isSubtitle && !isImage && !lastSegment.contains('.'))

            if (isDirectory && displayName.lowercase() in IGNORED_DIRS) continue

            // Extract optional poster <img> or inline IMDb rating from parent card in portal pages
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
                isImage = isImage,
                inlinePosterUrl = poster,
                inlineImdbRating = inlineRating
            )
        }
        return entries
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
        runCatching {
            Jsoup.parse(html).title().trim().takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun decodeSegment(segment: String): String =
        runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)

    private fun ensureTrailingSlash(url: String): String =
        if (url.endsWith("/") || url.contains("?")) url else "$url/"

    private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|GiB|MiB|KiB|G|M|K)\b""", RegexOption.IGNORE_CASE)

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
