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
        "mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "mts", "m3u8",
        "flv", "f4v", "wmv", "asf", "mpg", "mpeg", "vob", "ogv", "ogm", "divx", "3gp", "rmvb"
    )

    // Strictly text-based subtitle formats supported by ExoPlayer (excludes binary VobSub `.sub` which crashes SubRipParser!)
    val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

    val AUDIO_EXTENSIONS = setOf("mka", "ac3", "eac3", "aac", "mp3", "flac", "ogg", "opus", "dts", "wav", "m4a")

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    // Known non-video file extensions so dotted folder names (e.g. `The.Twilight.Zone.1959`) are never misclassified as files
    private val KNOWN_NON_MEDIA_FILE_EXTENSIONS = setOf(
        "txt", "nfo", "sfv", "md5", "sha1", "idx", "sub", "rar", "zip", "7z", "tar", "gz",
        "iso", "exe", "msi", "apk", "pdf", "doc", "docx", "html", "htm", "php", "xml",
        "json", "torrent", "url", "lnk", "db", "ini", "cfg", "log", "bak", "part", "tmp"
    )

    private val IGNORED_DIRS = setOf(
        "_h5ai", "cgi-bin", "assets", "static", "css", "js", "fonts", "images", "img",
        "icons", "wp-content", "wp-includes", "wp-admin", "thumbnails", "thumbs", "sample",
        "samples", "extras", "featurettes", "trailers", "software", "games", "pc games",
        "games - pc", "games - pc 2", "games - pc 3", "pc game backup", "consoles game",
        "console games", "android apps & games", "android", "apps", "ebooks", "music", "mp3", "songs"
    )

    private val IMDB_REGEX = Regex("""(?i)imdb[:\s]*([0-9]\.[0-9])""")
    private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(GB|MB|KB|GiB|MiB|KiB|G|M|K)\b""", RegexOption.IGNORE_CASE)
    private val EPISODE_TAG_REGEX = Regex("""(?i)\b(?:s(\d{1,2})\s*[.\-_ ]?\s*e(\d{1,3})|(\d{1,2})x(\d{1,3}))\b""")

    fun parseH5aiJson(jsonBody: String, baseUrl: String): List<DirectoryEntry> {
        val root = runCatching { json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = root["items"]?.jsonArray ?: return emptyList()
        val normalizedBase = ensureTrailingSlash(BdixNetworkFactory.normalizeMediaUrl(baseUrl))
        val baseUri = runCatching { URI(normalizedBase) }.getOrNull() ?: return emptyList()
        val origin = "${baseUri.scheme}://${baseUri.authority}"
        val currentDecodedPath = decodeSegment(baseUri.rawPath ?: "/").trimEnd('/')

        val entries = mutableListOf<DirectoryEntry>()

        for (element in items) {
            val obj = element as? JsonObject ?: continue
            val href = obj["href"]?.jsonPrimitive?.content?.trim('\r', '\n', '\t') ?: continue
            if (href.isEmpty() || href.contains("_h5ai", ignoreCase = true)) continue

            val normalizedHref = href.replace('\\', '/').trimEnd('/')
            val decodedHref = decodeSegment(normalizedHref).trimEnd('/')
            if (decodedHref == currentDecodedPath || decodedHref.isEmpty()) continue

            val isDir = href.endsWith("/")
            val size = obj["size"]?.jsonPrimitive?.longOrNull
            val resolvedRaw = resolveDirectoryHref(normalizedBase, href)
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
        val normalizedPageUrl = ensureTrailingSlash(BdixNetworkFactory.normalizeMediaUrl(pageUrl))
        val doc = Jsoup.parse(html, normalizedPageUrl)
        val pageUri = runCatching { URI(normalizedPageUrl) }.getOrNull() ?: return emptyList()
        val pageDecodedPath = decodeSegment(pageUri.rawPath ?: "/").trimEnd('/') + "/"

        val entries = mutableListOf<DirectoryEntry>()
        val seen = mutableSetOf<String>()

        for (anchor in doc.select("a[href]")) {
            val rawHref = anchor.attr("href").trim('\r', '\n', '\t')
            val trimmedCheck = rawHref.trim()
            if (trimmedCheck.isEmpty() ||
                trimmedCheck.startsWith("#") ||
                trimmedCheck.startsWith("javascript:", ignoreCase = true) ||
                trimmedCheck.startsWith("mailto:", ignoreCase = true) ||
                trimmedCheck.startsWith("?")
            ) continue

            val linkText = anchor.text().trim()
            if (linkText.equals("Parent Directory", ignoreCase = true) ||
                linkText.equals("To Parent Directory", ignoreCase = true) ||
                linkText == "../" ||
                linkText == ".." ||
                rawHref == "../" ||
                rawHref == "./" ||
                rawHref == "/" ||
                rawHref.contains("_h5ai", ignoreCase = true)
            ) continue

            // Resolve href safely WITHOUT java.net.URL mangling `#`, filename `?`, or `:` in relative folder/file names!
            val rawAbs = resolveDirectoryHref(normalizedPageUrl, rawHref)
            val absUrl = BdixNetworkFactory.normalizeMediaUrl(rawAbs)
            if (absUrl.isEmpty() || !seen.add(absUrl)) continue

            val resolvedUri = runCatching { URI(absUrl) }.getOrNull() ?: continue
            val resolvedRawPath = resolvedUri.rawPath ?: ""
            val resolvedDecodedPath = decodeSegment(resolvedRawPath)
            val lastSegment = decodeSegment(resolvedRawPath.trimEnd('/').substringAfterLast('/'))
            val ext = lastSegment.substringAfterLast('.', "").lowercase()
            val isVideo = ext in VIDEO_EXTENSIONS
            val isSubtitle = ext in SUBTITLE_EXTENSIONS
            val isAudio = ext in AUDIO_EXTENSIONS
            val isImage = ext in IMAGE_EXTENSIONS

            val sameHost = resolvedUri.host.equals(pageUri.host, ignoreCase = true)
            if (!sameHost && !isVideo && !isSubtitle && !isAudio) continue

            // Compare DECODED paths so `%26` vs `&` or `%20` vs ` ` never lets parent breadcrumbs slip through
            val normResolvedDir = resolvedDecodedPath.trimEnd('/') + "/"
            if (sameHost && normResolvedDir.length < pageDecodedPath.length &&
                pageDecodedPath.startsWith(normResolvedDir, ignoreCase = true)
            ) continue
            if (sameHost && normResolvedDir.equals(pageDecodedPath, ignoreCase = true)) continue

            val displayName = when {
                lastSegment.isNotBlank() && (isVideo || isSubtitle || isAudio || isImage) -> lastSegment
                lastSegment.isNotBlank() && lastSegment.length >= linkText.trimEnd('/').length -> lastSegment
                linkText.isNotBlank() -> linkText.trimEnd('/')
                else -> lastSegment
            }
            if (displayName.isBlank()) continue

            val isKnownNonMediaFile = lastSegment.contains('.') && ext in KNOWN_NON_MEDIA_FILE_EXTENSIONS
            val isDirectory = rawHref.endsWith("/") ||
                (!isVideo && !isSubtitle && !isAudio && !isImage && !isKnownNonMediaFile)

            if (isDirectory && displayName.lowercase() in IGNORED_DIRS) continue

            val parentBlock = anchor.parent()
            val poster = anchor.selectFirst("img[src]")?.absUrl("src")?.takeIf { it.isNotBlank() }
                ?: parentBlock?.selectFirst("img[src]")?.absUrl("src")?.takeIf { it.isNotBlank() }
            val parentText = parentBlock?.text().orEmpty()
            val inlineRating = IMDB_REGEX.find(parentText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val sizeBytes = extractApproximateSize(parentText)

            val finalEntryUrl = if (isDirectory && !absUrl.endsWith("/")) "$absUrl/" else absUrl

            entries += DirectoryEntry(
                name = displayName,
                url = finalEntryUrl,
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

    /**
     * Filters companion subtitle / audio files from a directory so that playing Episode 1 inside a
     * 36-episode TV Series folder (like `The Twilight Zone (1959) Season 1`) ONLY attaches subtitles
     * matching THAT episode instead of flooding ExoPlayer with 36 unrelated files!
     */
    fun filterCompanionTracksForVideo(
        videoFileName: String,
        tracks: List<ExternalTrack>,
        maxTracks: Int = 8
    ): List<ExternalTrack> {
        if (tracks.isEmpty()) return emptyList()
        val videoStem = normalizeStem(videoFileName.substringBeforeLast('.'))
        val videoEpKey = extractEpisodeKey(videoFileName)

        // 1. Exact stem match or exact episode-code match (e.g. S01E01 / 1x01)
        val matched = tracks.filter { track ->
            val trackFile = decodeSegment(track.url.substringAfterLast('/').substringBefore('?'))
            val trackStem = normalizeStem(trackFile.substringBeforeLast('.'))
            val stemMatch = videoStem.length >= 4 && trackStem.length >= 4 &&
                (trackStem.startsWith(videoStem) || videoStem.startsWith(trackStem))
            val epMatch = videoEpKey != null && extractEpisodeKey(trackFile) == videoEpKey
            stemMatch || epMatch
        }
        if (matched.isNotEmpty()) {
            return matched.distinctBy { it.url }.take(maxTracks)
        }

        // 2. If this is a TV episode (has SxxExx / NxNN) and folder contains other episodes' subtitles,
        // DO NOT attach wrong episodes' subtitles!
        if (videoEpKey != null) {
            val genericOnly = tracks.filter { track ->
                val trackFile = decodeSegment(track.url.substringAfterLast('/').substringBefore('?'))
                extractEpisodeKey(trackFile) == null
            }
            return if (genericOnly.size <= 3) genericOnly.distinctBy { it.url } else emptyList()
        }

        // 3. Single-movie folder (e.g. `English.srt`, `Bangla.srt`): keep up to maxTracks
        return if (tracks.size <= maxTracks) tracks.distinctBy { it.url } else tracks.distinctBy { it.url }.take(maxTracks)
    }

    private fun extractEpisodeKey(text: String): String? {
        val m = EPISODE_TAG_REGEX.find(text) ?: return null
        val s = (m.groupValues[1].ifEmpty { m.groupValues[3] }).toIntOrNull() ?: return null
        val e = (m.groupValues[2].ifEmpty { m.groupValues[4] }).toIntOrNull() ?: return null
        return "s${s}e${e}"
    }

    private fun normalizeStem(text: String): String =
        text.lowercase().replace(Regex("""[^a-z0-9]+"""), "")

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

    /**
     * Resolves an HTML directory `href` against [base] safely even when folder/file names contain
     * colons (`:`), hashes (`#`), question marks (`Where Is Everybody?.mkv`), spaces, or backslashes.
     */
    internal fun resolveDirectoryHref(base: String, rawHref: String): String {
        val href = rawHref.trim('\r', '\n', '\t').replace('\\', '/')
        val trimmedLeading = href.trimStart()
        val origin = BdixNetworkFactory.originOf(base) ?: return href
        val cleanBase = ensureTrailingSlash(base).trimEnd('/')
        return when {
            trimmedLeading.startsWith("http://", ignoreCase = true) ||
                trimmedLeading.startsWith("https://", ignoreCase = true) -> trimmedLeading.trimEnd()
            trimmedLeading.startsWith("//") -> {
                val scheme = base.substringBefore("://", "http")
                "$scheme:${trimmedLeading.trimEnd()}"
            }
            href.startsWith("/") -> "$origin$href"
            href.startsWith("./") -> "$cleanBase/${href.removePrefix("./")}"
            href.startsWith("../") -> {
                var current = cleanBase
                var remaining = href
                while (remaining.startsWith("../")) {
                    remaining = remaining.removePrefix("../")
                    val slashIdx = current.lastIndexOf('/')
                    if (slashIdx > origin.length) {
                        current = current.substring(0, slashIdx)
                    }
                }
                "$current/$remaining"
            }
            else -> "$cleanBase/$href"
        }
    }

    private fun decodeSegment(segment: String): String =
        runCatching { URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment)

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
