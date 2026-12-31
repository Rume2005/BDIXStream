package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.parser.MediaMetadataParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.net.URLDecoder

data class CircleFtpCategorySpec(
    val id: Int,
    val name: String,
    val mediaType: MediaType,
    val languageHint: String? = null,
    val genreHint: String? = null
)

data class CircleFtpPageResponse(
    val posts: List<JsonObject>,
    val activePage: Int,
    val totalPages: Int,
    val totalItems: Int
)

/**
 * 100% null-safe, schema-resilient CircleFTP REST API (`http://new.circleftp.net:5000/api`)
 * parser, category registry, and domain-to-direct-IP stream fallback mapper.
 *
 * Handles every real-world CircleFTP JSON shape observed on `new.circleftp.net:5000/api`:
 * - `GET /api/home-page/getHomePagePosts` (`mostVisitedPosts`, `latestPost`, `categoryPosts`)
 * - `GET /api/categories` (dynamic category tree)
 * - `GET /api/posts?categoryExact=<id>&page=<p>&order=desc&limit=<n>`
 * - `GET /api/posts?order=desc&page=<p>&limit=<n>`
 * - `GET /api/posts?searchTerm=<q>&order=desc&page=<p>&limit=<n>`
 * - `GET /api/posts/<id>` (singleVideo -> direct URL string; series -> array of `{seasonName, episodes:[{title, link}]}`)
 */
object CircleFtpApi {

    const val PRIMARY_API_BASE = "http://new.circleftp.net:5000/api"
    const val FALLBACK_IP_API_BASE = "http://15.1.1.50:5000/api"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Verified CircleFTP Movie categories from `http://new.circleftp.net/`.
     */
    val DEFAULT_MOVIE_CATEGORIES: List<CircleFtpCategorySpec> = listOf(
        CircleFtpCategorySpec(80, "Featured", MediaType.MOVIE, languageHint = null, genreHint = null),
        CircleFtpCategorySpec(6, "English Movies", MediaType.MOVIE, languageHint = "English"),
        CircleFtpCategorySpec(2, "Hindi Movies", MediaType.MOVIE, languageHint = "Hindi"),
        CircleFtpCategorySpec(7, "Hindi Dubbed Movies", MediaType.MOVIE, languageHint = "Dual Audio"),
        CircleFtpCategorySpec(4, "South Indian Movies", MediaType.MOVIE, languageHint = "South Indian"),
        CircleFtpCategorySpec(3, "South Indian Dubbed Movies", MediaType.MOVIE, languageHint = "Hindi"),
        CircleFtpCategorySpec(8, "Foreign Language Movies", MediaType.MOVIE, languageHint = null),
        CircleFtpCategorySpec(1, "Animation Movies", MediaType.MOVIE, languageHint = "English", genreHint = "Animation"),
        CircleFtpCategorySpec(20, "Animation Dubbed Movies", MediaType.MOVIE, languageHint = "Dual Audio", genreHint = "Animation"),
        CircleFtpCategorySpec(85, "Documentary", MediaType.MOVIE, languageHint = "English", genreHint = "Documentary")
    )

    /**
     * Verified CircleFTP scripted TV Series & Anime categories from `http://new.circleftp.net/`.
     */
    val DEFAULT_SERIES_CATEGORIES: List<CircleFtpCategorySpec> = listOf(
        CircleFtpCategorySpec(9, "English & Foreign TV Series", MediaType.TV_SERIES, languageHint = "English"),
        CircleFtpCategorySpec(22, "Dubbed TV Series", MediaType.TV_SERIES, languageHint = "Dual Audio"),
        CircleFtpCategorySpec(21, "Anime Series", MediaType.TV_SERIES, languageHint = "Japanese", genreHint = "Anime")
    )

    /**
     * Verified CircleFTP TV Shows categories (Indian TV Shows, Hindi Serials, WWE, Award Shows).
     */
    val DEFAULT_TV_SHOW_CATEGORIES: List<CircleFtpCategorySpec> = listOf(
        CircleFtpCategorySpec(238, "Indian TV Show", MediaType.TV_SHOW, languageHint = "Hindi", genreHint = "Reality"),
        CircleFtpCategorySpec(5, "Hindi TV Serials", MediaType.TV_SHOW, languageHint = "Hindi", genreHint = "Drama"),
        CircleFtpCategorySpec(15, "WWE", MediaType.TV_SHOW, languageHint = "English", genreHint = "Sport"),
        CircleFtpCategorySpec(251, "Award Shows", MediaType.TV_SHOW, languageHint = "English", genreHint = "Variety")
    )

    val TV_SHOW_CATEGORY_IDS: Set<Int> = setOf(238, 5, 15, 251)

    const val RESOLVE_SCHEME_PREFIX = "circleftp://resolve?"

    private val NON_VIDEO_CATEGORY_KEYWORDS = listOf(
        "software", "game", "pc game", "android", "app", "tutorial", "ebook", "book",
        "music", "mp3", "wallpaper", "iso", "crack", "windows", "linux", "mac os", "driver"
    )

    /**
     * Verified CircleFTP domain -> BDIX direct IP fallback map.
     * Live DNS is always attempted first; direct IP is only used if ISP DNS fails.
     */
    private val HOST_TO_IP_MAP: Map<String, String> = mapOf(
        "new.circleftp.net" to "15.1.1.50",
        "index.circleftp.net" to "15.1.4.2",
        "index1.circleftp.net" to "15.1.4.9",
        "index2.circleftp.net" to "15.1.4.5",
        "ftp3.circleftp.net" to "15.1.4.7",
        "ftp4.circleftp.net" to "15.1.1.5",
        "ftp5.circleftp.net" to "15.1.1.15",
        "ftp6.circleftp.net" to "15.1.2.3",
        "ftp7.circleftp.net" to "15.1.4.8",
        "ftp8.circleftp.net" to "15.1.2.2",
        "ftp9.circleftp.net" to "15.1.2.12",
        "ftp10.circleftp.net" to "15.1.4.3",
        "ftp11.circleftp.net" to "15.1.2.6",
        "ftp12.circleftp.net" to "15.1.2.1",
        "ftp13.circleftp.net" to "15.1.1.18",
        "ftp15.circleftp.net" to "15.1.4.12",
        "ftp17.circleftp.net" to "15.1.3.8"
    )

    private val EPISODE_NUM_REGEX = Regex("""(?i)(?:S\d{1,2}\s*[\._:\-]?\s*E\s*:?\s*|Episode\s*:?\s*|\bEp?\s*:?\s*)0?(\d{1,4})\b""")
    private val SEASON_NUM_REGEX = Regex("""(?i)(?:season|s)\s*:?\s*0?(\d{1,2})""")
    private val ANY_INT_REGEX = Regex("""(\d+)""")
    private val YEAR_REGEX = Regex("""(19[5-9]\d|20[0-3]\d)""")
    private val RUNTIME_H_M_REGEX = Regex("""(?i)(?:(\d+)\s*h(?:r|rs|our|ours)?)?\s*(?:(\d+)\s*m(?:in|ins|inute|inutes)?)?""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    data class CircleResolveQuery(
        val title: String,
        val year: Int?,
        val mediaType: MediaType
    )

    fun buildCircleResolveUrl(title: String, year: Int?, mediaType: MediaType): String {
        val q = java.net.URLEncoder.encode(title.trim(), "UTF-8")
        val y = year?.toString().orEmpty()
        return "${RESOLVE_SCHEME_PREFIX}q=$q&y=$y&t=${mediaType.name}"
    }

    fun isCircleResolveUrl(url: String): Boolean =
        url.startsWith(RESOLVE_SCHEME_PREFIX, ignoreCase = true)

    fun parseCircleResolveUrl(url: String): CircleResolveQuery? {
        if (!isCircleResolveUrl(url)) return null
        val query = url.substringAfter('?', "")
        if (query.isBlank()) return null
        val params = query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx) to runCatching { URLDecoder.decode(part.substring(idx + 1), "UTF-8") }.getOrDefault("")
        }.toMap()
        val title = params["q"]?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val year = params["y"]?.toIntOrNull()
        val mediaType = params["t"]?.let { runCatching { MediaType.valueOf(it) }.getOrNull() } ?: MediaType.MOVIE
        return CircleResolveQuery(title, year, mediaType)
    }

    fun normalizeMatchKey(text: String): String =
        NON_ALNUM_REGEX.replace(text.lowercase(), " ").trim()

    /**
     * Picks the best real CircleFTP post from a `/api/posts?searchTerm=...` response matching
     * a preloaded title, release year, and media type (Movie vs TV Series / TV Show).
     */
    fun findBestMatchingPost(
        posts: List<JsonObject>,
        targetTitle: String,
        targetYear: Int?,
        targetType: MediaType
    ): JsonObject? {
        val wantNorm = normalizeMatchKey(targetTitle)
        val wantTokens = wantNorm.split(" ").filter { it.length >= 2 }.toSet()
        if (wantNorm.isBlank()) return null

        var bestPost: JsonObject? = null
        var bestScore = Int.MIN_VALUE

        for (raw in posts) {
            val obj = unwrapPostObject(raw)
            val typeStr = obj.str("type").orEmpty().lowercase()
            if (typeStr in setOf("singlefile", "multifile", "software", "game", "games", "app")) continue

            val postTitle = obj.str("name", "title") ?: continue
            val fullTitle = obj.str("title", "name").orEmpty()
            val normName = normalizeMatchKey(postTitle)
            val normFull = normalizeMatchKey(fullTitle)

            var score = 0
            // Media type affinity
            val isSeriesPost = typeStr == "series" || typeStr == "tv" || obj["content"] is JsonArray
            when (targetType) {
                MediaType.MOVIE -> score += if (!isSeriesPost) 35 else -25
                MediaType.TV_SERIES -> score += if (isSeriesPost) 35 else -15
                MediaType.TV_SHOW -> score += if (isSeriesPost) 25 else 10 // TV Shows on CircleFTP can be series or singleVideo specials (WWE/Awards)
            }

            // Title matching score
            when {
                normName == wantNorm || normFull == wantNorm -> score += 100
                normFull.startsWith(wantNorm) || normName.startsWith(wantNorm) -> score += 75
                normFull.contains(wantNorm) || normName.contains(wantNorm) -> score += 55
                else -> {
                    val candTokens = (normName + " " + normFull).split(" ").filter { it.length >= 2 }.toSet()
                    val overlap = wantTokens.count { it in candTokens }
                    if (wantTokens.isNotEmpty() && overlap > 0) {
                        score += (overlap * 50) / wantTokens.size
                    } else {
                        score -= 60
                    }
                }
            }

            // Year affinity
            if (targetYear != null) {
                val postYear = obj.str("year")?.let { YEAR_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
                    ?: YEAR_REGEX.find(fullTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (postYear != null) {
                    val diff = kotlin.math.abs(postYear - targetYear)
                    score += when {
                        diff == 0 -> 25
                        diff == 1 -> 12
                        diff <= 3 -> 0
                        else -> -15
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestPost = obj
            }
        }

        return if (bestScore >= 25) bestPost else null
    }

    // ---- Null-safe, never-throwing kotlinx.serialization JSON accessors ----

    fun JsonElement?.asObj(): JsonObject? = this as? JsonObject

    fun JsonElement?.asArr(): JsonArray? = this as? JsonArray

    fun JsonElement?.asStr(): String? {
        val prim = this as? JsonPrimitive ?: return null
        if (prim is JsonNull) return null
        val text = prim.content.trim()
        if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
        return text
    }

    fun JsonElement?.asInt(): Int? = asStr()?.toIntOrNull()

    fun JsonElement?.asDouble(): Double? = asStr()?.toDoubleOrNull()

    fun JsonObject.str(vararg keys: String): String? {
        for (k in keys) {
            val v = this[k].asStr()
            if (v != null) return v
        }
        return null
    }

    fun isCircleFtpHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase()
        return lower.endsWith("circleftp.net") || lower.startsWith("15.1.")
    }

    /**
     * Converts a `*.circleftp.net` URL into its verified BDIX direct IP URL (e.g. `ftp4.circleftp.net` -> `15.1.1.5`).
     * Returns `null` if the URL is not a mapped CircleFTP domain or already uses an IP.
     */
    fun toDirectIpUrl(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val directIp = HOST_TO_IP_MAP[host] ?: return null
        return url.replaceFirst(host, directIp, ignoreCase = true)
    }

    /**
     * Given an API URL targeting `new.circleftp.net:5000`, returns the `15.1.1.50:5000` direct IP mirror (or vice versa).
     */
    fun alternateApiUrl(url: String): String? = when {
        url.contains("new.circleftp.net", ignoreCase = true) ->
            url.replace("new.circleftp.net", "15.1.1.50", ignoreCase = true)
        url.contains("15.1.1.50", ignoreCase = true) ->
            url.replace("15.1.1.50", "new.circleftp.net", ignoreCase = true)
        else -> null
    }

    fun uploadsBaseFromApi(apiBase: String): String =
        apiBase.trimEnd('/').removeSuffix("/api") + "/uploads/"

    fun resolveMediaLink(apiBase: String, rawLink: String): String {
        val cleaned = rawLink.trim().replace('\\', '/')
        val resolved = when {
            cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true) -> cleaned
            cleaned.startsWith("//") -> "http:$cleaned"
            cleaned.startsWith("/") -> "${BdixNetworkFactory.originOf(apiBase).orEmpty()}$cleaned"
            cleaned.matches(Regex("""(?i)^(?:[a-z0-9-]+\.circleftp\.net|15\.1\.\d+\.\d+)(?::\d+)?/.*""")) -> "http://$cleaned"
            else -> "${apiBase.trimEnd('/').removeSuffix("/api")}/$cleaned"
        }
        return BdixNetworkFactory.normalizeMediaUrl(resolved)
    }

    fun resolvePosterUrl(uploadsBase: String, image: String?, imageSm: String?): String? {
        val raw = image?.takeIf { it.isNotBlank() } ?: imageSm?.takeIf { it.isNotBlank() } ?: return null
        val full = when {
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
            raw.startsWith("//") -> "http:$raw"
            raw.startsWith("/") -> "${BdixNetworkFactory.originOf(uploadsBase).orEmpty()}$raw"
            else -> "$uploadsBase${raw.trimStart('/')}"
        }
        return BdixNetworkFactory.normalizeMediaUrl(full)
    }

    /**
     * Parses `GET /api/posts?...` JSON into posts + pagination safely without ever throwing on JsonNull.
     */
    fun parsePostsPage(rawJson: String): CircleFtpPageResponse {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return CircleFtpPageResponse(emptyList(), 1, 1, 0)
        val rootObj = root.asObj()
        val postsArr = rootObj?.get("posts").asArr()
            ?: rootObj?.get("data").asArr()
            ?: root.asArr()
            ?: return CircleFtpPageResponse(emptyList(), 1, 1, 0)

        val posts = postsArr.mapNotNull { it.asObj() }
        val pagination = rootObj?.get("pagination").asObj()
        val active = pagination?.get("active").asInt() ?: pagination?.get("page").asInt() ?: 1
        val pages = pagination?.get("pages").asInt() ?: pagination?.get("totalPages").asInt() ?: 1
        val total = pagination?.get("total").asInt() ?: posts.size
        return CircleFtpPageResponse(posts, active, pages.coerceAtLeast(1), total)
    }

    /**
     * Parses `GET /api/home-page/getHomePagePosts` JSON, returning `(postObject, optionalCategoryHint)` pairs
     * from `mostVisitedPosts`, `latestPost`, and `categoryPosts[].posts`.
     */
    fun parseHomePagePosts(rawJson: String): List<Pair<JsonObject, CircleFtpCategorySpec?>> {
        val rootObj = runCatching { json.parseToJsonElement(rawJson).asObj() }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Pair<JsonObject, CircleFtpCategorySpec?>>()

        fun collectArray(arr: JsonArray?, hint: CircleFtpCategorySpec?) {
            arr?.forEach { el ->
                el.asObj()?.let { out += it to hint }
            }
        }

        collectArray(rootObj["mostVisitedPosts"].asArr(), null)
        collectArray(rootObj["latestPost"].asArr(), null)
        collectArray(rootObj["latestPosts"].asArr(), null)
        collectArray(rootObj["featuredPosts"].asArr(), null)

        rootObj["categoryPosts"].asArr()?.forEach { rowEl ->
            val rowObj = rowEl.asObj() ?: return@forEach
            val catId = rowObj["id"].asInt() ?: -1
            val catName = rowObj.str("name", "title").orEmpty()
            val hint = findOrInferCategorySpec(catId, catName)
            collectArray(rowObj["posts"].asArr(), hint)
        }

        return out
    }

    /**
     * Parses `GET /api/categories` and extracts additional Movie/Series category IDs (e.g. Bangla Movies, Korean Drama)
     * while filtering out software/games/apps.
     */
    fun parseCategories(rawJson: String): List<CircleFtpCategorySpec> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.asArr()
            ?: root.asObj()?.get("categories").asArr()
            ?: root.asObj()?.get("data").asArr()
            ?: return emptyList()

        val result = mutableListOf<CircleFtpCategorySpec>()
        fun visit(obj: JsonObject) {
            val id = obj["id"].asInt()
            val name = obj.str("name", "title")
            if (id != null && !name.isNullOrBlank()) {
                val lower = name.lowercase()
                val isNonVideo = NON_VIDEO_CATEGORY_KEYWORDS.any { it in lower }
                if (!isNonVideo) {
                    findOrInferCategorySpec(id, name)?.let { result += it }
                }
            }
            obj["subCategory"].asArr()?.forEach { child -> child.asObj()?.let(::visit) }
            obj["children"].asArr()?.forEach { child -> child.asObj()?.let(::visit) }
        }

        arr.forEach { el -> el.asObj()?.let(::visit) }
        return result.distinctBy { it.id }
    }

    fun findOrInferCategorySpec(id: Int, name: String): CircleFtpCategorySpec? {
        DEFAULT_MOVIE_CATEGORIES.firstOrNull { it.id == id }?.let { return it }
        DEFAULT_SERIES_CATEGORIES.firstOrNull { it.id == id }?.let { return it }
        DEFAULT_TV_SHOW_CATEGORIES.firstOrNull { it.id == id }?.let { return it }

        val lower = name.lowercase()
        if (NON_VIDEO_CATEGORY_KEYWORDS.any { it in lower }) return null

        val isTvShow = id in TV_SHOW_CATEGORY_IDS ||
            lower.contains("tv show") || lower.contains("serial") || lower.contains("wwe") ||
            lower.contains("award") || lower.contains("reality") || lower.contains("talk show") ||
            lower.contains("natok") || lower.contains("comedy show") || lower.contains("game show")
        val isSeries = !isTvShow && (
            lower.contains("series") || lower.contains("anime") || lower.contains("k-drama") ||
                lower.contains("kdrama") || lower.contains("drama") || lower.contains("season")
            )
        val isMovie = !isTvShow && !isSeries && (
            lower.contains("movie") || lower.contains("film") || lower.contains("cinema") ||
                lower.contains("documentary") || lower.contains("animation") || lower.contains("featured") ||
                lower.contains("bangla") || lower.contains("hindi") || lower.contains("english") ||
                lower.contains("south") || lower.contains("korean") || lower.contains("dual")
            )
        if (!isTvShow && !isSeries && !isMovie) return null

        val mediaType = when {
            isTvShow -> MediaType.TV_SHOW
            isSeries -> MediaType.TV_SERIES
            else -> MediaType.MOVIE
        }
        val language = when {
            lower.contains("dual") || lower.contains("dubbed") -> "Dual Audio"
            lower.contains("bangla") || lower.contains("bengali") || lower.contains("natok") -> "Bangla"
            lower.contains("hindi") || lower.contains("indian") -> "Hindi"
            lower.contains("south") -> "South Indian"
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("korean") || lower.contains("k-drama") -> "Korean"
            lower.contains("anime") || lower.contains("japanese") -> "Japanese"
            lower.contains("turkish") -> "Turkish"
            lower.contains("english") -> "English"
            else -> null
        }
        val genre = when {
            lower.contains("anime") -> "Anime"
            lower.contains("animation") || lower.contains("cartoon") -> "Animation"
            lower.contains("documentary") -> "Documentary"
            lower.contains("reality") -> "Reality"
            lower.contains("award") -> "Variety"
            lower.contains("drama") || lower.contains("natok") || lower.contains("serial") -> "Drama"
            lower.contains("wwe") || lower.contains("sport") -> "Sport"
            lower.contains("horror") -> "Horror"
            lower.contains("action") -> "Action"
            lower.contains("comedy") -> "Comedy"
            else -> null
        }
        return CircleFtpCategorySpec(id, name.trim(), mediaType, language, genre)
    }

    /**
     * Parses a CircleFTP summary post JSON object into a [MediaItemEntity].
     * Returns `null` for non-video posts (`singleFile`, `multiFile`, software, games) or invalid payloads.
     * NEVER throws on `JsonNull` or unexpected field types!
     */
    fun parseSummaryPost(
        server: BdixServerEntity,
        apiBase: String,
        uploadsBase: String,
        rawObj: JsonObject,
        categoryHint: CircleFtpCategorySpec? = null
    ): MediaItemEntity? {
        val obj = unwrapPostObject(rawObj)
        val postId = obj.str("id", "_id") ?: return null
        val typeStr = obj.str("type").orEmpty().lowercase()

        // Strictly skip software/games/archive posts
        if (typeStr in setOf("singlefile", "multifile", "software", "game", "games", "app", "other")) {
            return null
        }

        val rawTitle = obj.str("title", "name") ?: return null
        val shortName = obj.str("name")
        val categoryNames = extractCategoryNames(obj, categoryHint)
        val isTvShowCategory = isTvShowPost(obj, categoryNames, categoryHint, rawTitle)

        val contentEl = obj["content"]
        val mediaType = when {
            isTvShowCategory -> MediaType.TV_SHOW
            typeStr in setOf("series", "tv", "tvseries", "show") -> MediaType.TV_SERIES
            typeStr in setOf("singlevideo", "movie", "video") -> MediaType.MOVIE
            contentEl is JsonArray -> MediaType.TV_SERIES
            categoryHint != null -> categoryHint.mediaType
            else -> MediaType.MOVIE
        }

        val year = obj.str("year")?.let { YEAR_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
        val quality = obj.str("quality")
        val posterUrl = resolvePosterUrl(uploadsBase, obj.str("image"), obj.str("imageSm"))
        val overview = obj.str("metaData", "description", "overview")
        val runtimeMinutes = parseWatchTimeMinutes(obj.str("watchTime", "duration"))

        val rating = obj["imdbRating"].asDouble()
            ?: obj["rating"].asDouble()
            ?: obj["imdb"].asDouble()

        val combinedContext = "${categoryNames.joinToString("/")}/$rawTitle ${overview.orEmpty()}"
        val parsed = MediaMetadataParser.parse(rawTitle, combinedContext, rating)

        val language = resolveLanguage(rawTitle, categoryNames, categoryHint, parsed.language)
        val genres = resolveGenres(categoryNames, categoryHint, parsed.genres, mediaType)

        val displayTitle = cleanCircleTitle(shortName, rawTitle, parsed.cleanTitle)
        val itemId = MediaMetadataParser.deterministicId(server.id, "circleftp", postId)
        val postApiUrl = "${apiBase.trimEnd('/')}/posts/$postId"

        return MediaItemEntity(
            id = itemId,
            serverId = server.id,
            serverName = server.name,
            title = displayTitle,
            originalFileName = rawTitle,
            mediaType = mediaType,
            streamUrl = postApiUrl,
            folderUrl = postApiUrl,
            remotePostId = postId,
            posterUrl = posterUrl,
            language = language,
            genres = genres.joinToString(", "),
            primaryGenre = genres.first(),
            releaseYear = year ?: parsed.releaseYear,
            imdbRating = rating ?: parsed.imdbRating,
            imdbId = obj.str("imdbId", "imdb_id") ?: parsed.imdbId,
            overview = overview,
            quality = quality ?: parsed.quality,
            runtimeMinutes = runtimeMinutes
        )
    }

    private fun isTvShowPost(
        obj: JsonObject,
        categoryNames: List<String>,
        categoryHint: CircleFtpCategorySpec?,
        rawTitle: String
    ): Boolean {
        if (categoryHint?.mediaType == MediaType.TV_SHOW) return true
        val catArr = obj["categories"].asArr()
        if (catArr != null) {
            for (el in catArr) {
                val cid = el.asObj()?.get("id").asInt() ?: el.asInt()
                if (cid != null && cid in TV_SHOW_CATEGORY_IDS) return true
            }
        }
        val joined = (categoryNames.joinToString(" ") + " " + rawTitle).lowercase()
        return joined.contains("tv show") || joined.contains("indian tv") || joined.contains("hindi tv serial") ||
            joined.contains("wwe") || joined.contains("award show") || joined.contains("kapil sharma") ||
            joined.contains("shark tank") || joined.contains("bigg boss") || joined.contains("masterchef") ||
            joined.contains("kaun banega crorepati") || joined.contains("bangla natok")
    }

    /**
     * Parses a CircleFTP detail payload (`GET /api/posts/{id}` or embedded `content`) into a playable
     * Movie (`streamUrl = direct mp4/mkv`) or TV Series / TV Show (`episodes = Season/Episode direct links`).
     * NEVER throws on `JsonNull`!
     */
    fun parsePostDetail(
        server: BdixServerEntity,
        apiBase: String,
        uploadsBase: String,
        baseItem: MediaItemEntity,
        rawPostObj: JsonObject
    ): PostDetailResult? {
        val postObj = unwrapPostObject(rawPostObj)
        val postId = postObj.str("id", "_id") ?: baseItem.remotePostId
        val rawTitle = postObj.str("title", "name") ?: baseItem.originalFileName
        val quality = postObj.str("quality") ?: baseItem.quality
        val overview = baseItem.overview ?: postObj.str("metaData", "description", "overview")
        val runtimeMinutes = baseItem.runtimeMinutes ?: parseWatchTimeMinutes(postObj.str("watchTime", "duration"))
        val circlePoster = resolvePosterUrl(uploadsBase, postObj.str("image"), postObj.str("imageSm"))
        val posterUrl = circlePoster ?: baseItem.posterUrl
        val categoryNames = extractCategoryNames(postObj, null)
        val year = baseItem.releaseYear ?: postObj.str("year")?.let { YEAR_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

        val rating = baseItem.imdbRating
            ?: postObj["imdbRating"].asDouble()
            ?: postObj["rating"].asDouble()

        val parsed = MediaMetadataParser.parse(rawTitle, "${categoryNames.joinToString("/")}/$rawTitle ${overview.orEmpty()}", rating)
        val language = if (baseItem.language == "Unknown" || baseItem.language == "English") {
            resolveLanguage(rawTitle, categoryNames, null, baseItem.language)
        } else baseItem.language

        val genres = resolveGenres(categoryNames, null, baseItem.genreList() + parsed.genres, baseItem.mediaType)
        val postApiUrl = postId?.let { "${apiBase.trimEnd('/')}/posts/$it" } ?: baseItem.folderUrl

        val contentEl = postObj["content"]
        val episodesArr = contentEl.asArr()
        if (episodesArr != null) {
            val episodes = parseSeriesContentArray(
                server = server,
                apiBase = apiBase,
                baseItem = baseItem,
                contentArray = episodesArr,
                defaultQuality = quality
            )
            if (episodes.isEmpty()) return null
            val sortedEps = episodes.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            val finalType = if (baseItem.mediaType == MediaType.TV_SHOW || isTvShowPost(postObj, categoryNames, null, rawTitle)) {
                MediaType.TV_SHOW
            } else {
                MediaType.TV_SERIES
            }
            val updated = baseItem.copy(
                mediaType = finalType,
                remotePostId = postId,
                folderUrl = postApiUrl,
                streamUrl = sortedEps.first().streamUrl,
                posterUrl = posterUrl,
                overview = overview,
                quality = quality,
                releaseYear = year,
                imdbRating = rating,
                runtimeMinutes = runtimeMinutes,
                language = language,
                genres = genres.joinToString(", "),
                primaryGenre = genres.first(),
                seasonCount = sortedEps.map { it.seasonNumber }.distinct().size,
                episodeCount = sortedEps.size
            )
            return PostDetailResult(updated, sortedEps)
        }

        val directVideo = contentEl.asStr()
        if (directVideo != null && isValidVideoLink(directVideo)) {
            val normalizedLink = resolveMediaLink(apiBase, directVideo)
            val decodedFile = runCatching { URLDecoder.decode(normalizedLink.substringAfterLast('/'), "UTF-8") }
                .getOrDefault(rawTitle)
            val finalType = if (baseItem.mediaType == MediaType.TV_SHOW) MediaType.TV_SHOW else MediaType.MOVIE
            val updated = baseItem.copy(
                mediaType = finalType,
                remotePostId = postId,
                folderUrl = postApiUrl,
                streamUrl = normalizedLink,
                originalFileName = decodedFile,
                posterUrl = posterUrl,
                overview = overview,
                quality = quality ?: MediaMetadataParser.parse(decodedFile, normalizedLink).quality,
                releaseYear = year,
                imdbRating = rating,
                runtimeMinutes = runtimeMinutes,
                language = language,
                genres = genres.joinToString(", "),
                primaryGenre = genres.first()
            )
            return PostDetailResult(updated, emptyList())
        }

        return null
    }

    /**
     * Extracts the first playable direct video URL directly from a raw `/api/posts/{id}` JSON string.
     */
    fun extractDirectStreamUrl(postApiUrl: String, rawJson: String): String? {
        val rootObj = runCatching { json.parseToJsonElement(rawJson).asObj() }.getOrNull() ?: return null
        val postObj = unwrapPostObject(rootObj)
        val apiBase = postApiUrl.substringBefore("/posts/")
        val contentEl = postObj["content"]

        val directStr = contentEl.asStr()
        if (directStr != null && isValidVideoLink(directStr)) {
            return resolveMediaLink(apiBase, directStr)
        }

        val arr = contentEl.asArr() ?: return null
        for (seasonEl in arr) {
            val sObj = seasonEl.asObj() ?: continue
            // Shape A: [{ seasonName, episodes: [{ title, link }] }]
            val eps = sObj["episodes"].asArr()
            if (eps != null) {
                for (epEl in eps) {
                    val link = epEl.asObj()?.str("link", "url", "src") ?: continue
                    if (isValidVideoLink(link)) return resolveMediaLink(apiBase, link)
                }
            }
            // Shape B: flat array of [{ title, link }]
            val flatLink = sObj.str("link", "url", "src")
            if (flatLink != null && isValidVideoLink(flatLink)) {
                return resolveMediaLink(apiBase, flatLink)
            }
        }
        return null
    }

    private fun parseSeriesContentArray(
        server: BdixServerEntity,
        apiBase: String,
        baseItem: MediaItemEntity,
        contentArray: JsonArray,
        defaultQuality: String?
    ): List<EpisodeEntity> {
        val episodes = mutableListOf<EpisodeEntity>()
        val usedSeasonNumbers = mutableSetOf<Int>()
        contentArray.forEachIndexed { sIdx, sEl ->
            val sObj = sEl.asObj() ?: return@forEachIndexed
            val epArr = sObj["episodes"].asArr() ?: sObj["files"].asArr() ?: sObj["links"].asArr()
            if (epArr != null) {
                val seasonName = sObj.str("seasonName", "name", "title").orEmpty()
                // Remove 4-digit years (e.g. "1959") and codec/quality tokens (e.g. "10bit", "5.1") before parsing season number
                val seasonCleaned = YEAR_REGEX.replace(seasonName, " ")
                    .replace(Regex("""(?i)\b(?:720p|1080p|2160p|480p|4k|x264|x265|h264|h265|10bit|8bit|5\.1|7\.1)\b"""), " ")
                val parsedSeason = SEASON_NUM_REGEX.find(seasonCleaned)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: ANY_INT_REGEX.find(seasonCleaned)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..99 }
                    ?: (sIdx + 1)
                val seasonNum = if (parsedSeason in usedSeasonNumbers && parsedSeason <= 0) (sIdx + 1) else parsedSeason
                usedSeasonNumbers += seasonNum

                epArr.forEachIndexed { eIdx, eEl ->
                    val epObj = eEl.asObj() ?: return@forEachIndexed
                    val rawLink = epObj.str("link", "url", "src", "file", "video") ?: return@forEachIndexed
                    if (!isValidVideoLink(rawLink)) return@forEachIndexed
                    val normalizedLink = resolveMediaLink(apiBase, rawLink)
                    val epTitleRaw = epObj.str("title", "name") ?: "Episode ${eIdx + 1}"
                    val epNum = EPISODE_NUM_REGEX.find(epTitleRaw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: MediaMetadataParser.parse(epTitleRaw, normalizedLink).episodeNumber
                        ?: (eIdx + 1)
                    val decodedFile = runCatching { URLDecoder.decode(normalizedLink.substringAfterLast('/'), "UTF-8") }
                        .getOrDefault(epTitleRaw)
                    episodes += EpisodeEntity(
                        id = MediaMetadataParser.deterministicId(baseItem.id, "s$seasonNum", "e$epNum", normalizedLink),
                        mediaItemId = baseItem.id,
                        serverId = server.id,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        title = epTitleRaw,
                        streamUrl = normalizedLink,
                        fileName = decodedFile,
                        quality = MediaMetadataParser.parse(epTitleRaw, normalizedLink).quality ?: defaultQuality
                    )
                }
            } else {
                // Flat episode list fallback
                val rawLink = sObj.str("link", "url", "src", "file", "video") ?: return@forEachIndexed
                if (!isValidVideoLink(rawLink)) return@forEachIndexed
                val normalizedLink = resolveMediaLink(apiBase, rawLink)
                val epTitleRaw = sObj.str("title", "name") ?: "Episode ${sIdx + 1}"
                val parsedEp = MediaMetadataParser.parse(epTitleRaw, normalizedLink)
                val seasonNum = parsedEp.seasonNumber ?: 1
                val epNum = EPISODE_NUM_REGEX.find(epTitleRaw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: parsedEp.episodeNumber
                    ?: (sIdx + 1)
                val decodedFile = runCatching { URLDecoder.decode(normalizedLink.substringAfterLast('/'), "UTF-8") }
                    .getOrDefault(epTitleRaw)
                episodes += EpisodeEntity(
                    id = MediaMetadataParser.deterministicId(baseItem.id, "s$seasonNum", "e$epNum", normalizedLink),
                    mediaItemId = baseItem.id,
                    serverId = server.id,
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = epTitleRaw,
                    streamUrl = normalizedLink,
                    fileName = decodedFile,
                    quality = parsedEp.quality ?: defaultQuality
                )
            }
        }
        return episodes
    }

    private fun unwrapPostObject(obj: JsonObject): JsonObject {
        if (obj.containsKey("id") || obj.containsKey("content") || obj.containsKey("title")) return obj
        return obj["post"].asObj() ?: obj["data"].asObj() ?: obj
    }

    private fun extractCategoryNames(obj: JsonObject, categoryHint: CircleFtpCategorySpec?): List<String> {
        val names = mutableListOf<String>()
        val catArr = obj["categories"].asArr()
        catArr?.forEach { el ->
            when {
                el is JsonObject -> el.str("name", "title")?.let { names += it }
                el is JsonPrimitive && el !is JsonNull -> {
                    val str = el.asStr()
                    val numId = str?.toIntOrNull()
                    if (numId != null) {
                        (DEFAULT_MOVIE_CATEGORIES + DEFAULT_SERIES_CATEGORIES)
                            .firstOrNull { it.id == numId }
                            ?.let { names += it.name }
                    } else if (!str.isNullOrBlank()) {
                        names += str
                    }
                }
            }
        }
        if (categoryHint != null && names.none { it.equals(categoryHint.name, ignoreCase = true) }) {
            names += categoryHint.name
        }
        return names.distinct()
    }

    private fun resolveLanguage(
        rawTitle: String,
        categoryNames: List<String>,
        categoryHint: CircleFtpCategorySpec?,
        parsedLanguage: String
    ): String {
        val lowerTitle = rawTitle.lowercase()
        val catsLower = categoryNames.joinToString(" ").lowercase()

        return when {
            "dual audio" in lowerTitle || "multi audio" in lowerTitle || "hindi dubbed" in lowerTitle ||
                "hindi dub" in lowerTitle || "dubbed" in catsLower -> "Dual Audio"
            "bangla" in lowerTitle || "bengali" in lowerTitle || "bangla" in catsLower || "natok" in catsLower -> "Bangla"
            "korean" in lowerTitle || "k-drama" in lowerTitle || "korean" in catsLower -> "Korean"
            "tamil" in lowerTitle -> "Tamil"
            "telugu" in lowerTitle -> "Telugu"
            "malayalam" in lowerTitle -> "Malayalam"
            "kannada" in lowerTitle -> "Kannada"
            "south indian" in catsLower || "south" in lowerTitle -> "South Indian"
            "anime" in catsLower || "japanese" in lowerTitle -> "Japanese"
            "hindi" in lowerTitle || "hindi" in catsLower || "bollywood" in lowerTitle || "indian tv" in catsLower -> "Hindi"
            "turkish" in lowerTitle || "turkish" in catsLower -> "Turkish"
            "spanish" in lowerTitle -> "Spanish"
            "chinese" in lowerTitle || "mandarin" in lowerTitle -> "Chinese"
            "english" in catsLower -> "English"
            categoryHint?.languageHint != null -> categoryHint.languageHint
            parsedLanguage.isNotBlank() && parsedLanguage != "Unknown" -> parsedLanguage
            else -> "English"
        }
    }

    private fun resolveGenres(
        categoryNames: List<String>,
        categoryHint: CircleFtpCategorySpec?,
        parsedGenres: List<String>,
        mediaType: MediaType
    ): List<String> {
        val genericIgnored = setOf(
            "movies", "movie", "series", "tv series", "featured", "english movies", "hindi movies",
            "english & foreign tv series", "dubbed tv series", "hindi dubbed movies",
            "english & foreign hindi dubbed movies", "foreign language movies",
            "south indian movies", "south indian dubbed movies", "uncategorized"
        )
        val result = mutableListOf<String>()
        categoryHint?.genreHint?.let { result += it }
        parsedGenres.filterNot { it.equals("Uncategorized", true) }.forEach { result += it }
        categoryNames.forEach { cat ->
            val l = cat.lowercase()
            when {
                "anime" in l -> result += "Anime"
                "animation" in l -> result += "Animation"
                "documentary" in l -> result += "Documentary"
                "wwe" in l -> result += "Sport"
                "serial" in l || "tv show" in l || "natok" in l || "drama" in l -> result += "Drama"
                "award" in l -> result += "Drama"
                l !in genericIgnored -> result += cat
            }
        }
        val clean = result.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return clean.ifEmpty {
            if (mediaType == MediaType.TV_SERIES) listOf("Drama") else listOf("Feature Film")
        }
    }

    private fun cleanCircleTitle(shortName: String?, rawTitle: String, parsedClean: String): String {
        val cleanShort = shortName?.trim()
            ?.replace(Regex("""\s*\((?:19\d{2}|20\d{2})[^)]*\)\s*$"""), "")
            ?.trim()
            ?.takeIf { it.length >= 2 }
        if (cleanShort != null) return cleanShort
        return parsedClean.takeIf { it.length >= 2 } ?: rawTitle.trim()
    }

    fun parseWatchTimeMinutes(watchTime: String?): Int? {
        if (watchTime.isNullOrBlank()) return null
        val trimmed = watchTime.trim()
        trimmed.toIntOrNull()?.takeIf { it in 1..600 }?.let { return it }
        val match = RUNTIME_H_M_REGEX.find(trimmed) ?: return null
        val h = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
        val m = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val total = h * 60 + m
        return total.takeIf { it in 1..600 }
    }

    private fun isValidVideoLink(link: String): Boolean {
        val t = link.trim().replace('\\', '/')
        if (t.length < 5) return false
        if (t.equals("null", ignoreCase = true) || t.equals("undefined", ignoreCase = true)) return false
        return t.startsWith("http://", true) ||
            t.startsWith("https://", true) ||
            t.startsWith("//") ||
            t.startsWith("/") ||
            t.contains("circleftp.net/", ignoreCase = true) ||
            t.startsWith("15.1.")
    }
}
