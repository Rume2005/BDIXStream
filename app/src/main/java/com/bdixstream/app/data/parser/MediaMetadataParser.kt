package com.bdixstream.app.data.parser

import com.bdixstream.app.data.model.MediaType
import java.net.URLDecoder
import java.security.MessageDigest

data class ParsedMediaInfo(
    val cleanTitle: String,
    val mediaType: MediaType,
    val releaseYear: Int?,
    val language: String,
    val genres: List<String>,
    val quality: String?,
    val imdbRating: Double?,
    val imdbId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val episodeTitle: String?
)

/**
 * Intelligent filename & directory-path parser tailored to real-world Bangladesh BDIX FTP
 * directory layouts (DhakaFlix, FTPBD, CircleFTP, SamOnline, DiscoveryFTP, Apache/h5ai indexes).
 */
object MediaMetadataParser {

    private val SEASON_EPISODE_REGEX = Regex(
        """(?i)(?:^|[\s._\-\[\(])S(\d{1,2})\s*[\._\-]?\s*E(\d{1,3})(?:[\s._\-\]\)]|$)"""
    )
    private val ALT_SE_REGEX = Regex(
        """(?i)(?:^|[\s._\-])(\d{1,2})x(\d{1,3})(?:[\s._\-]|$)"""
    )
    private val EPISODE_ONLY_REGEX = Regex(
        """(?i)(?:^|[\s._\-\[\(])(?:Ep(?:isode)?|E)[\s._\-]?(\d{1,3})(?:[\s._\-\]\)]|$)"""
    )
    private val SEASON_FOLDER_REGEX = Regex(
        """(?i)\b(?:Season|S)[\s._\-]?(\d{1,2})\b"""
    )
    private val YEAR_REGEX = Regex("""(?<!\d)(19[5-9]\d|20[0-2]\d)(?!\d)""")
    private val IMDB_RATING_REGEX = Regex("""(?i)(?:imdb[\s._\-:]*|★\s*)([0-9]\.[0-9])""")
    private val IMDB_ID_REGEX = Regex("""\b(tt\d{7,9})\b""", RegexOption.IGNORE_CASE)

    private val QUALITY_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\b(2160p|4K|UHD)\b""") to "4K",
        Regex("""(?i)\b(1080p|FHD)\b""") to "1080p",
        Regex("""(?i)\b(720p|HD)\b""") to "720p",
        Regex("""(?i)\b(480p|SD|DVDScr|DVDRip)\b""") to "480p"
    )

    private val NOISE_TOKEN_REGEX = Regex(
        """(?i)\b(2160p|1080p|720p|480p|360p|4k|uhd|fhd|hdrip|web[\-. ]?dl|webrip|bluray|blu[\-. ]?ray|brrip|bdrip|dvdrip|hdcam|camrip|ts|hc|x264|x265|h\.?264|h\.?265|hevc|av1|10bit|8bit|hdr10\+?|hdr|dv|dolby|atmos|aac|ac3|eac3|dts|ddp5\.?1|dd5\.?1|5\.1|2\.0|yts|yify|rarbg|psa|galaxy|galaxyrg|ettv|eztv|ntg|amzn|nf|dsnp|hmax|esub|msub|esubs|subbed|dubbed|uncut|extended|remastered|proper|repack|dual[\-. ]?audio|multi[\-. ]?audio|hindi|english|bangla|bengali|tamil|telugu|malayalam|korean|japanese|chinese|spanish|turkish|french|german|hq|org|line|clean)\b"""
    )

    private val SERIES_PATH_HINTS = listOf(
        "tv series", "tv-series", "tv_series", "tv shows", "tv-shows", "web series", "web-series",
        "series", "korean drama", "k-drama", "kdrama", "c-drama", "turkish series",
        "bangla natok", "natok", "anime", "cartoon series", "sitcom", "miniseries", "mini-series"
    )

    private val LANGUAGE_RULES: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\b(dual[\s._\-]?audio|multi[\s._\-]?audio|hindi[\s._\-+]+eng(?:lish)?|eng(?:lish)?[\s._\-+]+hindi)\b""") to "Dual Audio",
        Regex("""(?i)\b(bangla|bengali|kolkata|dhallywood|tollywood\s*bangla|bd\s*movies?|bangladeshi)\b""") to "Bangla",
        Regex("""(?i)\b(hindi|bollywood)\b""") to "Hindi",
        Regex("""(?i)\b(korean|k[\-\s]?drama|kdrama)\b""") to "Korean",
        Regex("""(?i)\b(tamil|kollywood)\b""") to "Tamil",
        Regex("""(?i)\b(telugu|tollywood)\b""") to "Telugu",
        Regex("""(?i)\b(malayalam|mollywood)\b""") to "Malayalam",
        Regex("""(?i)\b(kannada|sandalwood)\b""") to "Kannada",
        Regex("""(?i)\b(south[\s._\-]?indian|south[\s._\-]?hindi)\b""") to "South Indian",
        Regex("""(?i)\b(japanese|anime)\b""") to "Japanese",
        Regex("""(?i)\b(chinese|mandarin|cantonese|c[\-\s]?drama)\b""") to "Chinese",
        Regex("""(?i)\b(turkish)\b""") to "Turkish",
        Regex("""(?i)\b(spanish|esp)\b""") to "Spanish",
        Regex("""(?i)\b(french)\b""") to "French",
        Regex("""(?i)\b(persian|iranian)\b""") to "Persian",
        Regex("""(?i)\b(english|hollywood)\b""") to "English"
    )

    private val GENRE_RULES: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\b(action)\b""") to "Action",
        Regex("""(?i)\b(adventure)\b""") to "Adventure",
        Regex("""(?i)\b(anime)\b""") to "Anime",
        Regex("""(?i)\b(animation|animated|cartoon)\b""") to "Animation",
        Regex("""(?i)\b(comedy|sitcom|stand[\-\s]?up)\b""") to "Comedy",
        Regex("""(?i)\b(crime|gangster|mafia)\b""") to "Crime",
        Regex("""(?i)\b(documentary|docuseries)\b""") to "Documentary",
        Regex("""(?i)\b(drama|k[\-\s]?drama|natok)\b""") to "Drama",
        Regex("""(?i)\b(family|kids)\b""") to "Family",
        Regex("""(?i)\b(fantasy)\b""") to "Fantasy",
        Regex("""(?i)\b(history|historical)\b""") to "History",
        Regex("""(?i)\b(horror|scary)\b""") to "Horror",
        Regex("""(?i)\b(mystery|detective)\b""") to "Mystery",
        Regex("""(?i)\b(romance|romantic)\b""") to "Romance",
        Regex("""(?i)\b(sci[\-\s]?fi|science[\-\s]?fiction)\b""") to "Sci-Fi",
        Regex("""(?i)\b(thriller|suspense)\b""") to "Thriller",
        Regex("""(?i)\b(war)\b""") to "War",
        Regex("""(?i)\b(biography|biopic)\b""") to "Biography",
        Regex("""(?i)\b(sports?)\b""") to "Sport"
    )

    fun parse(
        fileName: String,
        fullUrlOrPath: String,
        inlineImdbRating: Double? = null
    ): ParsedMediaInfo {
        val decodedPath = runCatching { URLDecoder.decode(fullUrlOrPath, "UTF-8") }
            .getOrDefault(fullUrlOrPath)
        val pathSegments = decodedPath
            .substringAfter("://", decodedPath)
            .substringAfter("/", "")
            .split("/")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val fileBase = stripKnownMediaExtension(fileName)
        val parentFolder = if (pathSegments.size >= 2) pathSegments[pathSegments.size - 2] else ""
        val grandParentFolder = if (pathSegments.size >= 3) pathSegments[pathSegments.size - 3] else ""
        val combinedContext = "$decodedPath $fileBase"

        // 1. Detect Season / Episode & TV Series classification
        var season: Int? = null
        var episode: Int? = null
        var episodeTitle: String? = null

        val seMatch = SEASON_EPISODE_REGEX.find(fileBase)
        val altMatch = if (seMatch == null) ALT_SE_REGEX.find(fileBase) else null

        if (seMatch != null) {
            season = seMatch.groupValues[1].toIntOrNull()
            episode = seMatch.groupValues[2].toIntOrNull()
            episodeTitle = extractEpisodeTitleAfterMatch(fileBase, seMatch.range.last + 1)
        } else if (altMatch != null) {
            season = altMatch.groupValues[1].toIntOrNull()
            episode = altMatch.groupValues[2].toIntOrNull()
            episodeTitle = extractEpisodeTitleAfterMatch(fileBase, altMatch.range.last + 1)
        } else {
            val epOnly = EPISODE_ONLY_REGEX.find(fileBase)
            val parentSeason = SEASON_FOLDER_REGEX.find(parentFolder)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (epOnly != null) {
                episode = epOnly.groupValues[1].toIntOrNull()
                season = parentSeason ?: 1
                episodeTitle = extractEpisodeTitleAfterMatch(fileBase, epOnly.range.last + 1)
            } else if (parentSeason != null) {
                season = parentSeason
                episode = 1
            }
        }

        val pathLower = decodedPath.lowercase()
        val isSeriesPath = SERIES_PATH_HINTS.any { hint -> pathLower.contains(hint) }
        val mediaType = if (season != null || episode != null || isSeriesPath) {
            MediaType.TV_SERIES
        } else {
            MediaType.MOVIE
        }

        // 2. Release year: check filename first, then parent folders
        val releaseYear = extractYear(fileBase)
            ?: extractYear(parentFolder)
            ?: extractYear(grandParentFolder)

        // 3. Quality badge
        val quality = QUALITY_PATTERNS.firstOrNull { it.first.containsMatchIn(combinedContext) }?.second

        // 4. IMDb rating / ID embedded in filename or HTML portal
        val imdbRating = inlineImdbRating
            ?: IMDB_RATING_REGEX.find(combinedContext)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                ?.takeIf { it in 1.0..10.0 }
        val imdbId = IMDB_ID_REGEX.find(combinedContext)?.groupValues?.getOrNull(1)

        // 5. Language inference (filename takes precedence over folder path for Dual Audio etc.)
        val language = LANGUAGE_RULES.firstOrNull { it.first.containsMatchIn(fileBase) }?.second
            ?: LANGUAGE_RULES.firstOrNull { it.first.containsMatchIn(decodedPath) }?.second
            ?: "English"

        // 6. Genres inferred from path / filename
        val detectedGenres = GENRE_RULES
            .filter { it.first.containsMatchIn(combinedContext) }
            .map { it.second }
            .distinct()
            .ifEmpty {
                if (language == "Korean" && mediaType == MediaType.TV_SERIES) listOf("Drama")
                else listOf("Uncategorized")
            }

        // 7. Clean title extraction
        val cleanTitle = if (mediaType == MediaType.TV_SERIES) {
            extractSeriesTitle(fileBase, parentFolder, grandParentFolder, seMatch ?: altMatch)
        } else {
            cleanRawTitle(fileBase).ifBlank { cleanRawTitle(parentFolder) }
        }.ifBlank { fileBase }

        return ParsedMediaInfo(
            cleanTitle = cleanTitle,
            mediaType = mediaType,
            releaseYear = releaseYear,
            language = language,
            genres = detectedGenres,
            quality = quality,
            imdbRating = imdbRating,
            imdbId = imdbId,
            seasonNumber = if (mediaType == MediaType.TV_SERIES) (season ?: 1) else null,
            episodeNumber = if (mediaType == MediaType.TV_SERIES) (episode ?: 1) else null,
            episodeTitle = episodeTitle?.takeIf { it.isNotBlank() }
        )
    }

    private fun extractSeriesTitle(
        fileBase: String,
        parentFolder: String,
        grandParentFolder: String,
        seMatch: MatchResult?
    ): String {
        // If parent folder is "Season 01", grandparent folder is typically the cleanest series title!
        if (SEASON_FOLDER_REGEX.containsMatchIn(parentFolder) && grandParentFolder.isNotBlank() && !isCategoryFolder(grandParentFolder)) {
            val cleaned = cleanRawTitle(grandParentFolder)
            if (cleaned.length >= 2) return cleaned
        }

        // Otherwise check text before S01E01 in the filename
        if (seMatch != null && seMatch.range.first > 1) {
            val beforeTag = fileBase.substring(0, seMatch.range.first)
            val cleaned = cleanRawTitle(beforeTag)
            if (cleaned.length >= 2) return cleaned
        }

        // Fall back to parent folder if it isn't a generic category folder like "TV Series"
        if (parentFolder.isNotBlank() && !isCategoryFolder(parentFolder) && !SEASON_FOLDER_REGEX.containsMatchIn(parentFolder)) {
            val cleaned = cleanRawTitle(parentFolder)
            if (cleaned.length >= 2) return cleaned
        }

        return cleanRawTitle(fileBase)
    }

    private fun isCategoryFolder(folderName: String): Boolean {
        val lower = folderName.trim().lowercase()
        if (YEAR_REGEX.matches(lower)) return true
        val genericFolders = setOf(
            "movies", "movie", "tv series", "tv-series", "tv_series", "tv shows", "web series",
            "series", "hindi", "hindi movies", "english", "english movies", "bangla", "bangla movies",
            "korean", "korean drama", "anime", "south indian", "tamil", "telugu", "dual audio",
            "4k", "1080p", "720p", "hollywood", "bollywood", "action", "drama", "horror", "comedy",
            "thriller", "sci-fi", "animation", "natok", "bangla natok", "all movies", "new release"
        )
        return lower in genericFolders
    }

    private fun extractEpisodeTitleAfterMatch(fileBase: String, startIndex: Int): String? {
        if (startIndex >= fileBase.length) return null
        val tail = fileBase.substring(startIndex)
        val cleaned = cleanRawTitle(tail)
        return cleaned.takeIf { it.length in 2..60 }
    }

    private fun extractYear(input: String): Int? =
        YEAR_REGEX.findAll(input)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .lastOrNull { it in 1950..2029 }

    private val SQUARE_BRACKETS_REGEX = Regex("""\[[^\]]*\]""")
    private val PAREN_YEAR_REGEX = Regex("""\((?:19\d{2}|20\d{2})[^)]*\)""")
    private val CURLY_BRACES_REGEX = Regex("""\{[^}]*\}""")
    private val DASH_SEP_REGEX = Regex("""\s+-\s+""")
    private val TRAILING_YEAR_REGEX = Regex("""\s+(19[5-9]\d|20[0-3]\d)\s*$""")
    private val EMPTY_PARENS_REGEX = Regex("""\s*\(\s*\)\s*""")
    private val EDGE_PUNCT_REGEX = Regex("""^[\s\-:|]+|[\s\-:|]+$""")
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

    fun cleanRawTitle(raw: String): String {
        var s = SQUARE_BRACKETS_REGEX.replace(raw, " ")
        s = PAREN_YEAR_REGEX.replace(s, " ")
        s = CURLY_BRACES_REGEX.replace(s, " ")
            .replace('.', ' ')
            .replace('_', ' ')
        s = DASH_SEP_REGEX.replace(s, " ")

        // Strip everything starting from resolution or quality release tags
        val firstNoise = NOISE_TOKEN_REGEX.find(s)
        if (firstNoise != null && firstNoise.range.first > 2) {
            s = s.substring(0, firstNoise.range.first)
        } else {
            s = NOISE_TOKEN_REGEX.replace(s, " ")
        }

        // Remove trailing standalone year if still present
        s = TRAILING_YEAR_REGEX.replace(s, "")
        s = EMPTY_PARENS_REGEX.replace(s, " ")
        s = EDGE_PUNCT_REGEX.replace(s, "")
        s = MULTI_SPACE_REGEX.replace(s, " ").trim()

        return s
    }

    private val MEDIA_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "m2ts", "mpg", "mpeg", "3gp", "vob",
        "srt", "vtt", "ass", "ssa", "sub", "mka", "ac3", "aac", "mp3", "flac", "dts", "ogg", "m4a"
    )

    private fun stripKnownMediaExtension(input: String): String {
        val lastDot = input.lastIndexOf('.')
        if (lastDot <= 0 || lastDot >= input.length - 1) return input
        val ext = input.substring(lastDot + 1).lowercase()
        return if (ext in MEDIA_EXTENSIONS) input.substring(0, lastDot) else input
    }

    fun deterministicId(vararg parts: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(parts.joinToString("|").lowercase().toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
