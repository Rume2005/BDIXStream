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
 * Parses Apache/Nginx/Caddy/lighttpd HTML autoindexes, h5ai JSON responses (including DhakaFlix shares),
 * and generic BDIX PHP/HTML media portal listings with safe URL normalization.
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
        "android", "apps", "ebooks", "music", "mp3", "audio", "songs", "tutorial", "tutorials"
    )

    private val IMDB_REGEX = Regex("""(?i)imdb[:\s]*([0-9]\.[0-9])""")
    private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|GiB|MiB|KiB|G|M|K)\b""", RegexOption.IGNORE_CASE)

    /**
     * Parses h5ai POST API JSON response: {"items": [{"href": "/...", "size": 123, "time": ...}]}
     * Properly preserves share prefixes (e.g., /DHAKA-FLIX-14/) and safely percent-encodes paths.
     */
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
                isImage = !isDir && ext in IMAGE_EXTENSIONS
            )
        }
        return entries.distinctBy { it.url }
    }

    /**
     * Parses Apache/Nginx/h5ai HTML directory listings and BDIX media portal pages.
     */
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
            // Allow same-host links OR direct video links hosted on mirror subdomains (e.g. fs1.circleftp.net)
            val resolvedPath = resolvedUri.rawPath ?: ""
            val lastSegment = decodeSegment(resolvedPath.trimEnd('/').substringAfterLast('/'))
            val ext = lastSegment.substringAfterLast('.', "").lowercase()
            val isVideo = ext in VIDEO_EXTENSIONS
            val isSubtitle = ext in SUBTITLE_EXTENSIONS
            val isImage = ext in IMAGE_EXTENSIONS

            val sameHost = resolvedUri.host.equals(pageUri.host, ignoreCase = true)
            if (!sameHost && !isVideo) continue

            // Skip links that go upward above current directory in autoindex
            if (sameHost && resolvedPath.length < pagePath.length && pagePath.startsWith(resolvedPath)) continue
            if (sameHost && resolvedPath.trimEnd('/') == pagePath.trimEnd('/')) continue

            val displayName = when {
                lastSegment.isNotBlank() && lastSegment.contains('.') -> lastSegment
                linkText.isNotBlank() -> linkText.trimEnd('/')
                else -> lastSegment
            }
            if (displayName.isBlank()) continue

            val isDirectory = rawHref.endsWith("/") ||
                (!isVideo && !isSubtitle && !isImage && !lastSegment.contains('.'))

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
                isImage = isImage,
                inlinePosterUrl = poster?.let { BdixNetworkFactory.normalizeMediaUrl(it) },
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
