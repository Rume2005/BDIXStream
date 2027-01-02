package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.parser.MediaMetadataParser
import java.net.URI

data class DirectLinkSource(
    val id: String,
    val title: String,
    val url: String,
    val fallbackUrl: String? = null,
    val serverTag: String,
    val mediaType: MediaType,
    val languageHint: String? = null,
    val genreHint: String? = null,
    val maxGroupingDepth: Int = 2
)

/**
 * Complete registry of ALL non-Games & non-Software sections under CircleFTP's
 * 3-line menu -> "Direct Link" (`http://new.circleftp.net/`):
 * - Movies (Animation, Animation Dubbed, English 1 & 2, English & Foreign Dubbed 1 & 2,
 *   Foreign Language, Hindi Archive, Tamil/Telugu 1 & 2, South Hindi Dubbed 1 & 2, Documentary)
 * - TV Series & Shows (English & Foreign TV Series FTP 4/6/7/9/10/11/12, Anime Series 1 & 2,
 *   Hindi TV Series, Dubbed TV Series & Shows, Indian TV Shows, English & Hindi Award Shows,
 *   WWE Wrestling, and Tutorial & Courses)
 *
 * Games, PC Games Backup, Console Games, Mobile Apps & Games, and Software are strictly excluded.
 */
object CircleFtpDirectLinks {

    const val DIR_POST_ID_PREFIX = "dir:"

    val SOURCES: List<DirectLinkSource> = listOf(
        // ---- Movies ----
        DirectLinkSource(
            id = "dl_anim_movies",
            title = "Animation Movies",
            url = "http://ftp5.circleftp.net/FILE/Animation%20Movies/",
            serverTag = "FTP 5",
            mediaType = MediaType.MOVIE,
            languageHint = "English",
            genreHint = "Animation"
        ),
        DirectLinkSource(
            id = "dl_anim_dub_movies",
            title = "Animation Dubbed Movies",
            url = "http://ftp5.circleftp.net/FILE/Animation%20Dubbed%20Movies/",
            serverTag = "FTP 5",
            mediaType = MediaType.MOVIE,
            languageHint = "Dual Audio",
            genreHint = "Animation"
        ),
        DirectLinkSource(
            id = "dl_eng_movies_1",
            title = "English Movies 1 (1995-2015)",
            url = "http://index.circleftp.net/FILE/English%20Movies/",
            serverTag = "Index 1",
            mediaType = MediaType.MOVIE,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_eng_movies_2",
            title = "English Movies 2 (2016-2026)",
            url = "http://index2.circleftp.net/FILE/English%20Movies/",
            serverTag = "Index 2",
            mediaType = MediaType.MOVIE,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_eng_dub_1",
            title = "English & Foreign Dubbed 1 (1995-2015)",
            url = "http://index.circleftp.net/FILE/English%20%26%20Foreign%20Dubbed%20Movies/",
            serverTag = "Index 1",
            mediaType = MediaType.MOVIE,
            languageHint = "Dual Audio"
        ),
        DirectLinkSource(
            id = "dl_eng_dub_2",
            title = "English & Foreign Dubbed 2 (2016-2026)",
            url = "http://index2.circleftp.net/FILE/English%20%26%20Foreign%20Dubbed%20Movies/",
            serverTag = "Index 2",
            mediaType = MediaType.MOVIE,
            languageHint = "Dual Audio"
        ),
        DirectLinkSource(
            id = "dl_foreign_movies",
            title = "Foreign Language Movies",
            url = "http://ftp5.circleftp.net/FILE/Foreign%20Language%20Movies/",
            serverTag = "FTP 5",
            mediaType = MediaType.MOVIE,
            languageHint = "Foreign"
        ),
        DirectLinkSource(
            id = "dl_hindi_movies",
            title = "Hindi Movies Archive",
            url = "http://index1.circleftp.net/FILE/Hindi%20Movies/",
            serverTag = "Index 1",
            mediaType = MediaType.MOVIE,
            languageHint = "Hindi"
        ),
        DirectLinkSource(
            id = "dl_south_1",
            title = "Tamil & Telugu 1 (2000-2023)",
            url = "http://ftp17.circleftp.net/FILE/Tamil%20Telugu%20%26%20Others/",
            serverTag = "FTP 17",
            mediaType = MediaType.MOVIE,
            languageHint = "South Indian"
        ),
        DirectLinkSource(
            id = "dl_south_2",
            title = "Tamil & Telugu 2 (2024+)",
            url = "http://ftp13.circleftp.net/FILE/Tamil%20Telugu%20%26%20Others/",
            serverTag = "FTP 13",
            mediaType = MediaType.MOVIE,
            languageHint = "South Indian"
        ),
        DirectLinkSource(
            id = "dl_south_dub_1",
            title = "South Hindi Dubbed 1 (2000-2023)",
            url = "http://ftp17.circleftp.net/FILE/Tamil%20Telugu%20%26%20Others%20Hindi%20Dubbed/",
            serverTag = "FTP 17",
            mediaType = MediaType.MOVIE,
            languageHint = "Dual Audio"
        ),
        DirectLinkSource(
            id = "dl_south_dub_2",
            title = "South Hindi Dubbed 2 (2024+)",
            url = "http://ftp13.circleftp.net/FILE/Tamil%20Telugu%20%26%20Others%20Hindi%20Dubbed/",
            serverTag = "FTP 13",
            mediaType = MediaType.MOVIE,
            languageHint = "Dual Audio"
        ),
        DirectLinkSource(
            id = "dl_documentary",
            title = "Documentary",
            url = "http://ftp5.circleftp.net/FILE/Documentary/",
            serverTag = "FTP 5",
            mediaType = MediaType.MOVIE,
            languageHint = "English",
            genreHint = "Documentary"
        ),

        // ---- TV Series, Anime, Indian TV, Award Shows, WWE & Tutorials ----
        DirectLinkSource(
            id = "dl_series_ftp4",
            title = "English & Foreign TV Series FTP 4",
            url = "http://ftp4.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 4",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp6",
            title = "English & Foreign TV Series FTP 6",
            url = "http://ftp6.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 6",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp7",
            title = "English & Foreign TV Series FTP 7",
            url = "http://ftp7.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 7",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp9",
            title = "English & Foreign TV Series FTP 9",
            url = "http://ftp9.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 9",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp10",
            title = "English & Foreign TV Series FTP 10",
            url = "http://ftp10.circleftp.net/FILE/File/English%20%26%20Foreign%20TV%20Series/",
            fallbackUrl = "http://ftp10.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 10",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp11",
            title = "English & Foreign TV Series FTP 11",
            url = "http://ftp11.circleftp.net/FILE/",
            fallbackUrl = "http://ftp11.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 11",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_series_ftp12",
            title = "English & Foreign TV Series FTP 12",
            url = "http://ftp12.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/",
            serverTag = "FTP 12",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English"
        ),
        DirectLinkSource(
            id = "dl_anime_1",
            title = "English & Foreign Anime Series 1",
            url = "http://ftp15.circleftp.net/FILE/English%20%26%20Foreign%20Anime%20Series/",
            serverTag = "FTP 15",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Japanese",
            genreHint = "Anime"
        ),
        DirectLinkSource(
            id = "dl_anime_2",
            title = "English & Foreign Anime Series 2",
            url = "http://ftp17.circleftp.net/FILE/English%20%26%20Foreign%20Anime%20Series/",
            serverTag = "FTP 17",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Japanese",
            genreHint = "Anime"
        ),
        DirectLinkSource(
            id = "dl_hindi_series",
            title = "Hindi TV Series",
            url = "http://ftp8.circleftp.net/FILE/Hindi%20TV%20Series/",
            serverTag = "FTP 8",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Hindi"
        ),
        DirectLinkSource(
            id = "dl_dubbed_series",
            title = "Dubbed TV Series & Shows",
            url = "http://ftp16.circleftp.net/FILE/Dubbed%20TV%20Series%20%26%20Shows/",
            serverTag = "FTP 16",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Dual Audio"
        ),
        DirectLinkSource(
            id = "dl_indian_tv",
            title = "Indian TV Shows",
            url = "http://ftp8.circleftp.net/FILE/Indian%20TV%20Shows/",
            serverTag = "FTP 8",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Hindi",
            genreHint = "Reality"
        ),
        DirectLinkSource(
            id = "dl_eng_awards",
            title = "English Awards Shows",
            url = "http://ftp5.circleftp.net/FILE/English%20Awards%20Show/",
            serverTag = "FTP 5",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English",
            genreHint = "Variety"
        ),
        DirectLinkSource(
            id = "dl_hindi_awards",
            title = "Hindi Awards Shows",
            url = "http://ftp8.circleftp.net/FILE/Hindi%20Awards%20Shows/",
            serverTag = "FTP 8",
            mediaType = MediaType.TV_SERIES,
            languageHint = "Hindi",
            genreHint = "Variety"
        ),
        DirectLinkSource(
            id = "dl_wwe",
            title = "WWE Wrestling",
            url = "http://ftp5.circleftp.net/FILE/WWE%20Wrestling/",
            serverTag = "FTP 5",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English",
            genreHint = "Sport"
        ),
        DirectLinkSource(
            id = "dl_tutorials",
            title = "Tutorial & Courses",
            url = "http://ftp3.circleftp.net/FILE/Tutorials%20%26%20Training/",
            serverTag = "FTP 3",
            mediaType = MediaType.TV_SERIES,
            languageHint = "English",
            genreHint = "Documentary"
        )
    )

    data class DirectLinkGroup(
        val id: String,
        val title: String,
        val sources: List<DirectLinkSource>
    )

    /**
     * Exact top-left 3-line "More" -> Direct Link category structure mirroring `http://new.circleftp.net/`
     * (strictly excluding Games & Software).
     */
    val DIRECT_LINK_GROUPS: List<DirectLinkGroup> by lazy {
        val byId = SOURCES.associateBy { it.id }
        listOf(
            DirectLinkGroup(
                id = "group_movies",
                title = "Movies",
                sources = listOfNotNull(
                    byId["dl_anim_movies"],
                    byId["dl_anim_dub_movies"],
                    byId["dl_eng_movies_1"],
                    byId["dl_eng_movies_2"],
                    byId["dl_eng_dub_1"],
                    byId["dl_eng_dub_2"],
                    byId["dl_foreign_movies"],
                    byId["dl_hindi_movies"],
                    byId["dl_south_1"],
                    byId["dl_south_2"],
                    byId["dl_south_dub_1"],
                    byId["dl_south_dub_2"]
                )
            ),
            DirectLinkGroup(
                id = "group_series",
                title = "TV Series",
                sources = listOfNotNull(
                    byId["dl_series_ftp4"],
                    byId["dl_series_ftp6"],
                    byId["dl_series_ftp7"],
                    byId["dl_series_ftp9"],
                    byId["dl_series_ftp10"],
                    byId["dl_series_ftp11"],
                    byId["dl_series_ftp12"],
                    byId["dl_anime_1"],
                    byId["dl_anime_2"],
                    byId["dl_hindi_series"],
                    byId["dl_dubbed_series"]
                )
            ),
            DirectLinkGroup(
                id = "group_indian_tv",
                title = "Indian TV Shows",
                sources = listOfNotNull(byId["dl_indian_tv"])
            ),
            DirectLinkGroup(
                id = "group_awards",
                title = "Award Shows",
                sources = listOfNotNull(byId["dl_eng_awards"], byId["dl_hindi_awards"])
            ),
            DirectLinkGroup(
                id = "group_wwe",
                title = "WWE Wrestling",
                sources = listOfNotNull(byId["dl_wwe"])
            ),
            DirectLinkGroup(
                id = "group_documentary",
                title = "Documentary",
                sources = listOfNotNull(byId["dl_documentary"])
            ),
            DirectLinkGroup(
                id = "group_tutorials",
                title = "Tutorial & Courses",
                sources = listOfNotNull(byId["dl_tutorials"])
            )
        )
    }

    fun findSourceById(id: String): DirectLinkSource? = SOURCES.firstOrNull { it.id == id }

    private val EXCLUDED_FOLDER_REGEX = Regex(
        """(?i)(^|\b)(games?\s*-\s*pc|pc\s*games?|console\s*games?|consoles?\s*game|android\s*apps|mobile\s*apps|software|softwares?|apk|iso|crack|repack|driver|drivers|windows\s*os|linux\s*iso)(\b|$)"""
    )

    private val PURE_YEAR_FOLDER_REGEX = Regex(
        """(?i)^\(?\s*(19\d{2}|20\d{2})\s*\)?(?:\s*[-–&]\s*(?:before|after|onwards|19\d{2}|20\d{2}|\d{2})|\s*\+)?(?:\s*(?:1080p|720p|4k|movies|series))?$"""
    )

    private val ALPHA_BUCKET_REGEX = Regex(
        """(?i)^(?:#|0\s*[-–]\s*9|[a-z]|[a-z]\s*[-–]\s*[a-z]|0\s*[-–]\s*9\s*&\s*[a-z]\s*[-–]\s*[a-z])$"""
    )

    private val YEAR_EXTRACT_REGEX = Regex("""\b(19[5-9]\d|20[0-3]\d)\b""")

    private val GROUPING_FOLDER_EXACT = setOf(
        "file", "files", "movies", "movie", "english movies", "hindi movies",
        "foreign language movies", "animation movies", "animation dubbed movies",
        "english & foreign dubbed movies", "english & foreign tv series",
        "english & foreign anime series", "hindi tv series", "dubbed tv series & shows",
        "indian tv shows", "english awards show", "english awards shows", "hindi awards shows",
        "wwe wrestling", "tutorials & training", "documentary", "documentaries",
        "tamil", "telugu", "malayalam", "kannada", "bangla", "bengali", "kolkata",
        "hindi", "english", "korean", "japanese", "chinese", "turkish", "spanish",
        "french", "german", "italian", "russian", "iranian", "thai", "indonesian",
        "arabic", "punjabi", "marathi", "gujarati", "dual audio", "hindi dubbed",
        "bangla dubbed", "south indian", "hollywood", "bollywood", "tollywood",
        "web series", "tv series", "tv shows", "anime", "anime series", "cartoon",
        "4k", "2160p", "1080p", "720p", "hevc", "bluray", "web-dl", "hd", "uhd",
        "raw", "smackdown", "nxt", "ppv", "ple", "wwe", "aew", "ufc",
        "old", "new", "latest", "classic", "collection", "collections", "others", "other",
        "ongoing", "completed", "complete", "finished", "dubbed", "subbed"
    )

    /**
     * Returns true if this folder belongs to Games or Software and MUST be excluded.
     */
    fun isExcludedGamesOrSoftware(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return true
        return EXCLUDED_FOLDER_REGEX.containsMatchIn(trimmed)
    }

    /**
     * Returns true if a directory inside a Direct Link server is a structural container
     * (Year bucket like `2024/`, `(1995) & Before/`, Alphabet bucket `A-F/`, or Language/Sub-category
     * container like `Tamil/`, `Korean/`, `1080p/`, `RAW/`) rather than an individual Movie or Series title.
     */
    fun isGroupingFolder(folderName: String, source: DirectLinkSource): Boolean {
        val clean = folderName.trim().trimEnd('/')
        if (clean.isEmpty()) return false
        val lower = clean.lowercase()

        if (PURE_YEAR_FOLDER_REGEX.matches(clean)) return true
        if (ALPHA_BUCKET_REGEX.matches(clean)) return true
        if (lower in GROUPING_FOLDER_EXACT) return true

        // Short category labels like "Tamil Movies", "Korean Movies", "Hindi Dubbed (2024)"
        if (clean.length <= 28 &&
            (lower.endsWith(" movies") || lower.endsWith(" series") || lower.endsWith(" shows") ||
                lower.endsWith(" anime") || lower.endsWith(" dubbed") || lower.endsWith(" drama") ||
                lower.endsWith(" dramas") || lower.endsWith(" & before") || lower.endsWith(" & others"))
        ) {
            return true
        }

        // Inside FTP 11 root `/FILE/`, top-level category folders like `English & Foreign TV Series` are grouping folders
        if (source.id == "dl_series_ftp11" && lower.contains("series")) return true

        return false
    }

    /**
     * Extracts a 4-digit release year from a year container folder (e.g. `2024` -> 2024),
     * skipping ranges like `1995 & Before` or `2000-2023`.
     */
    fun extractSingleYearFromContainer(folderName: String): Int? {
        val clean = folderName.trim().trimEnd('/')
        if (clean.contains("before", ignoreCase = true) || clean.contains("-") || clean.contains("–")) {
            return null
        }
        val matches = YEAR_EXTRACT_REGEX.findAll(clean).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        return if (matches.size == 1) matches.first() else null
    }

    /**
     * Returns true if this [MediaItemEntity] represents a CircleFTP Direct Link folder awaiting
     * on-demand video/episode resolution when opened or played.
     */
    fun isDirectLinkFolderItem(item: MediaItemEntity): Boolean {
        if (item.remotePostId?.startsWith(DIR_POST_ID_PREFIX) == true) return true
        val url = item.streamUrl.trim()
        if (!url.endsWith("/")) return false
        val host = runCatching { URI(url).host }.getOrNull()
        return CircleFtpApi.isCircleFtpHost(host)
    }

    /**
     * Converts a Direct Link directory entry (movie/series folder OR direct video file) into a
     * catalog [MediaItemEntity] with accurate language, genre, year, and deterministic ID.
     */
    fun buildMediaItem(
        server: BdixServerEntity,
        source: DirectLinkSource,
        entry: DirectoryEntry,
        inheritedYear: Int?,
        pathContext: String
    ): MediaItemEntity? {
        val rawName = entry.name.trim().trimEnd('/')
        if (rawName.isBlank() || isExcludedGamesOrSoftware(rawName)) return null
        if (rawName.equals("sample", ignoreCase = true)) return null

        val combinedPath = "$pathContext/$rawName"
        val parsed = MediaMetadataParser.parse(rawName, combinedPath, entry.inlineImdbRating)
        val cleanTitle = parsed.cleanTitle.ifBlank { rawName }

        val inferredLanguage = inferLanguage(combinedPath, parsed.language, source.languageHint)
        val genres = buildList {
            source.genreHint?.let { add(it) }
            addAll(parsed.genres.filter { it != "Uncategorized" })
        }.distinct().ifEmpty {
            listOf(if (source.mediaType == MediaType.MOVIE) "Drama" else "Series")
        }

        val releaseYear = parsed.releaseYear ?: inheritedYear
        val normalizedUrl = BdixNetworkFactory.normalizeMediaUrl(
            if (entry.isDirectory && !entry.url.endsWith("/")) "${entry.url}/" else entry.url
        )
        val itemId = MediaMetadataParser.deterministicId(server.id, "directlink", source.id, normalizedUrl)

        return MediaItemEntity(
            id = itemId,
            serverId = server.id,
            serverName = "CircleFTP • ${source.serverTag}",
            title = cleanTitle,
            originalFileName = rawName,
            mediaType = source.mediaType,
            streamUrl = normalizedUrl,
            folderUrl = if (entry.isDirectory) normalizedUrl else normalizedUrl.substringBeforeLast('/', normalizedUrl) + "/",
            remotePostId = if (entry.isDirectory) "$DIR_POST_ID_PREFIX$normalizedUrl" else null,
            posterUrl = entry.inlinePosterUrl,
            language = inferredLanguage,
            genres = genres.joinToString(", "),
            primaryGenre = genres.first(),
            releaseYear = releaseYear,
            imdbRating = entry.inlineImdbRating ?: parsed.imdbRating,
            imdbId = parsed.imdbId,
            quality = parsed.quality,
            fileSizeBytes = entry.sizeBytes
        )
    }

    private fun inferLanguage(pathContext: String, parsedLang: String, sourceHint: String?): String {
        val lower = pathContext.lowercase()
        return when {
            "dual audio" in lower || "multi audio" in lower || "hindi dubbed" in lower || "dubbed" in lower -> "Dual Audio"
            "bangla" in lower || "bengali" in lower || "kolkata" in lower -> "Bangla"
            "korean" in lower || "k-drama" in lower -> "Korean"
            "anime" in lower || "japanese" in lower -> "Japanese"
            "tamil" in lower && "telugu" !in lower -> "Tamil"
            "telugu" in lower && "tamil" !in lower -> "Telugu"
            "malayalam" in lower -> "Malayalam"
            "kannada" in lower -> "Kannada"
            "turkish" in lower -> "Turkish"
            "spanish" in lower -> "Spanish"
            "french" in lower -> "French"
            "chinese" in lower -> "Chinese"
            parsedLang != "Unknown" -> parsedLang
            !sourceHint.isNullOrBlank() -> sourceHint
            else -> "English"
        }
    }
}
