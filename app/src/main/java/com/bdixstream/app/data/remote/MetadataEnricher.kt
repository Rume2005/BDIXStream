package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Enriches CircleFTP Movies, TV Series, and TV Shows with official IMDb ratings, posters,
 * genres, languages, release years, and synopses using:
 * 1. OMDb API (exact IMDb rating, votes, genre, language, poster, plot — when user provides optional key)
 * 2. TMDB API (high-res posters, backdrops, genres, ratings — when user provides optional key)
 * 3. TVMaze API (zero-key free API for TV Series & TV Shows: ratings, posters, synopses, genres, IMDb IDs)
 * 4. IMDb Public Suggestion API (zero-key free endpoint for official IMDb posters & IMDb IDs across ALL Movies, TV Series & TV Shows!)
 * 5. Wikipedia REST Summary API (zero-key free fallback for missing movie/show synopses)
 */
class MetadataEnricher(private val baseClient: OkHttpClient) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val htmlTagRegex = Regex("""<[^>]*>""")

    private val client: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    suspend fun enrich(item: MediaItemEntity, settings: AppSettings): MediaItemEntity =
        withContext(Dispatchers.IO) {
            var current = item

            // 1. OMDb API (when user provides optional free API key)
            if (settings.omdbApiKey.isNotBlank()) {
                val omdbEnriched = enrichViaOmdb(current, settings.omdbApiKey)
                if (omdbEnriched != null) current = omdbEnriched
            }

            // 2. TMDB API (when user provides optional free API key)
            if (settings.tmdbApiKey.isNotBlank() &&
                (current.posterUrl.isNullOrBlank() || current.imdbRating == null || current.overview.isNullOrBlank())
            ) {
                val tmdbEnriched = enrichViaTmdb(current, settings.tmdbApiKey)
                if (tmdbEnriched != null) current = tmdbEnriched
            }

            // 3. TVMaze API (zero-key free API — works for BOTH TV Series AND TV Shows!)
            if (settings.enableTvMazeEnrichment &&
                (current.mediaType == MediaType.TV_SERIES || current.mediaType == MediaType.TV_SHOW) &&
                (current.imdbRating == null || current.posterUrl.isNullOrBlank() || current.overview.isNullOrBlank() || current.primaryGenre == "Uncategorized")
            ) {
                val tvMazeEnriched = enrichViaTvMaze(current)
                if (tvMazeEnriched != null) current = tvMazeEnriched
            }

            // 4. IMDb Public Suggestion API (zero-key free API — official IMDb poster & IMDb ID for Movies, TV Series, TV Shows!)
            if (current.posterUrl.isNullOrBlank() || current.imdbId.isNullOrBlank()) {
                val imdbEnriched = enrichViaImdbSuggestion(current)
                if (imdbEnriched != null) current = imdbEnriched
            }

            // 5. Wikipedia REST Summary fallback for missing synopses
            if (current.overview.isNullOrBlank()) {
                val wikiOverview = fetchWikipediaSynopsis(current.title)
                if (!wikiOverview.isNullOrBlank()) {
                    current = current.copy(overview = wikiOverview)
                }
            }

            // Only mark enriched if we actually resolved a poster (so offline/transient failures retry automatically!)
            current.copy(metadataEnriched = !current.posterUrl.isNullOrBlank())
        }

    /**
     * Ultra-fast poster-first hydrator used automatically in the background on startup, pagination,
     * and search so movie/series posters appear automatically without waiting for manual refresh.
     */
    suspend fun enrichPosterFast(item: MediaItemEntity, settings: AppSettings): MediaItemEntity =
        withContext(Dispatchers.IO) {
            if (!item.posterUrl.isNullOrBlank()) return@withContext item
            var current = item

            // Fast zero-key IMDb Suggestion API (works for Movies, TV Series & TV Shows in ~150ms)
            enrichViaImdbSuggestion(current)?.let { current = it }

            // Fallback to TVMaze for series/shows if IMDb suggestion had no poster
            if (current.posterUrl.isNullOrBlank() &&
                settings.enableTvMazeEnrichment &&
                (current.mediaType == MediaType.TV_SERIES || current.mediaType == MediaType.TV_SHOW)
            ) {
                enrichViaTvMaze(current)?.let { current = it }
            }

            // Optional user-provided TMDB / OMDb keys
            if (current.posterUrl.isNullOrBlank() && settings.tmdbApiKey.isNotBlank()) {
                enrichViaTmdb(current, settings.tmdbApiKey)?.let { current = it }
            }
            if (current.posterUrl.isNullOrBlank() && settings.omdbApiKey.isNotBlank()) {
                enrichViaOmdb(current, settings.omdbApiKey)?.let { current = it }
            }

            if (!current.posterUrl.isNullOrBlank()) {
                current.copy(metadataEnriched = true)
            } else {
                current
            }
        }

    private fun enrichViaImdbSuggestion(item: MediaItemEntity): MediaItemEntity? {
        return runCatching {
            val clean = item.title.trim()
            if (clean.length < 2) return null
            val firstChar = clean.lowercase().firstOrNull { it in 'a'..'z' || it in '0'..'9' } ?: 'a'
            val q = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
            val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$q.json"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 192 * 1024)
                with(CircleFtpApi) {
                    val root = json.parseToJsonElement(raw).asObj() ?: return null
                    val arr = root["d"].asArr() ?: return null
                    val candidates = arr.mapNotNull { it.asObj() }.filter { obj ->
                        val id = obj.str("id").orEmpty()
                        id.startsWith("tt", ignoreCase = true)
                    }
                    if (candidates.isEmpty()) return null

                    // Prefer exact IMDb ID match, then matching year, then first tt-entry with poster
                    val best = candidates.firstOrNull { !item.imdbId.isNullOrBlank() && it.str("id").equals(item.imdbId, true) }
                        ?: candidates.firstOrNull { item.releaseYear != null && it["y"].asInt() == item.releaseYear && it["i"].asObj()?.str("imageUrl") != null }
                        ?: candidates.firstOrNull { it["i"].asObj()?.str("imageUrl") != null }
                        ?: candidates.first()

                    val imdbId = best.str("id")
                    val year = best["y"].asInt()
                    val rawPoster = best["i"].asObj()?.str("imageUrl")
                    // Downscale huge IMDb CDN originals to crisp 420px portrait for fast, low-RAM loading
                    val optimizedPoster = rawPoster?.let { u ->
                        if (u.contains("_V1_.") && u.endsWith(".jpg", true)) {
                            u.replace("_V1_.", "_V1_UX420_.")
                        } else u
                    }
                    val castLine = best.str("s")

                    item.copy(
                        imdbId = item.imdbId ?: imdbId,
                        releaseYear = item.releaseYear ?: year,
                        posterUrl = item.posterUrl ?: optimizedPoster,
                        overview = item.overview ?: castLine?.let { "Starring $it" }
                    )
                }
            }
        }.getOrNull()
    }

    private fun fetchWikipediaSynopsis(title: String): String? {
        return runCatching {
            val encoded = URLEncoder.encode(title.trim().replace(' ', '_'), "UTF-8")
            val req = Request.Builder()
                .url("https://en.wikipedia.org/api/rest_v1/page/summary/$encoded")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 64 * 1024)
                with(CircleFtpApi) {
                    val obj = json.parseToJsonElement(raw).asObj() ?: return null
                    if (obj.str("type").equals("disambiguation", true)) return null
                    obj.str("extract")?.take(380)
                }
            }
        }.getOrNull()
    }

    private fun enrichViaOmdb(item: MediaItemEntity, apiKey: String): MediaItemEntity? {
        return runCatching {
            val queryPart = if (!item.imdbId.isNullOrBlank()) {
                "i=${URLEncoder.encode(item.imdbId, "UTF-8")}"
            } else {
                val qTitle = URLEncoder.encode(item.title, "UTF-8")
                val yearParam = item.releaseYear?.let { "&y=$it" }.orEmpty()
                val typeParam = if (item.mediaType == MediaType.MOVIE) "&type=movie" else "&type=series"
                "t=$qTitle$yearParam$typeParam"
            }
            val url = "https://www.omdbapi.com/?$queryPart&apikey=${URLEncoder.encode(apiKey, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 128 * 1024)
                with(CircleFtpApi) {
                    val obj = json.parseToJsonElement(raw).asObj() ?: return null
                    if (obj.str("Response") != "True") return null

                    val rating = obj["imdbRating"].asDouble()
                    val votes = obj.str("imdbVotes")?.takeIf { it != "N/A" }
                    val imdbId = obj.str("imdbID")?.takeIf { it != "N/A" }
                    val genreStr = obj.str("Genre")?.takeIf { it != "N/A" }
                    val langStr = obj.str("Language")?.takeIf { it != "N/A" }
                        ?.substringBefore(",")?.trim()
                    val year = obj.str("Year")?.take(4)?.toIntOrNull()
                    val poster = obj.str("Poster")?.takeIf { it.startsWith("http") }
                    val plot = obj.str("Plot")?.takeIf { it != "N/A" }
                    val runtime = obj.str("Runtime")?.substringBefore(" ")?.toIntOrNull()

                    val resolvedGenres = genreStr ?: item.genres
                    val resolvedPrimary = resolvedGenres.split(",").firstOrNull()?.trim()
                        ?.takeIf { it.isNotBlank() } ?: item.primaryGenre
                    val resolvedLang = normalizeLanguage(langStr) ?: item.language

                    item.copy(
                        imdbRating = rating ?: item.imdbRating,
                        imdbVotes = votes ?: item.imdbVotes,
                        imdbId = imdbId ?: item.imdbId,
                        genres = resolvedGenres,
                        primaryGenre = resolvedPrimary,
                        language = if (item.language == "Dual Audio") "Dual Audio" else resolvedLang,
                        releaseYear = year ?: item.releaseYear,
                        posterUrl = poster ?: item.posterUrl,
                        overview = plot ?: item.overview,
                        runtimeMinutes = runtime ?: item.runtimeMinutes
                    )
                }
            }
        }.getOrNull()
    }

    private fun enrichViaTmdb(item: MediaItemEntity, apiKey: String): MediaItemEntity? {
        return runCatching {
            val endpoint = if (item.mediaType == MediaType.MOVIE) "movie" else "tv"
            val qTitle = URLEncoder.encode(item.title, "UTF-8")
            val yearQuery = item.releaseYear?.let {
                if (endpoint == "tv") "&first_air_date_year=$it" else "&year=$it"
            }.orEmpty()
            val url = "https://api.themoviedb.org/3/search/$endpoint?query=$qTitle$yearQuery&api_key=${URLEncoder.encode(apiKey, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 256 * 1024)
                with(CircleFtpApi) {
                    val first = json.parseToJsonElement(raw).asObj()?.get("results").asArr()
                        ?.firstOrNull()?.asObj() ?: return null

                    val voteAvg = first["vote_average"].asDouble()
                        ?.takeIf { it > 0.0 }?.let { Math.round(it * 10.0) / 10.0 }
                    val posterPath = first.str("poster_path")?.takeIf { it.startsWith("/") }
                    val backdropPath = first.str("backdrop_path")?.takeIf { it.startsWith("/") }
                    val overview = first.str("overview")
                    val dateField = if (endpoint == "tv") "first_air_date" else "release_date"
                    val year = first.str(dateField)?.take(4)?.toIntOrNull()
                    val origLangCode = first.str("original_language")
                    val genreIds = first["genre_ids"].asArr()?.mapNotNull { it.asInt() }.orEmpty()
                    val mappedGenres = genreIds.mapNotNull { TMDB_GENRE_MAP[it] }.distinct()

                    val finalGenres = if (mappedGenres.isNotEmpty() && (item.primaryGenre == "Uncategorized" || item.primaryGenre == "Feature Film")) {
                        mappedGenres.joinToString(", ")
                    } else item.genres
                    val finalPrimary = if (mappedGenres.isNotEmpty() && (item.primaryGenre == "Uncategorized" || item.primaryGenre == "Feature Film")) {
                        mappedGenres.first()
                    } else item.primaryGenre

                    item.copy(
                        imdbRating = item.imdbRating ?: voteAvg,
                        posterUrl = item.posterUrl ?: posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                        backdropUrl = item.backdropUrl ?: backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" },
                        overview = item.overview ?: overview,
                        releaseYear = item.releaseYear ?: year,
                        genres = finalGenres,
                        primaryGenre = finalPrimary,
                        language = if (item.language == "Unknown") mapIsoLanguage(origLangCode) ?: item.language else item.language
                    )
                }
            }
        }.getOrNull()
    }

    private fun enrichViaTvMaze(item: MediaItemEntity): MediaItemEntity? {
        return runCatching {
            val q = URLEncoder.encode(item.title, "UTF-8")
            val req = Request.Builder()
                .url("https://api.tvmaze.com/singlesearch/shows?q=$q")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = BdixServerScanner.readCappedString(resp.body, 192 * 1024)
                with(CircleFtpApi) {
                    val obj = json.parseToJsonElement(raw).asObj() ?: return null
                    val rating = obj["rating"].asObj()?.get("average").asDouble()
                    val genres = obj["genres"].asArr()?.mapNotNull { it.asStr() }.orEmpty()
                    val lang = obj.str("language")
                    val premieredYear = obj.str("premiered")?.take(4)?.toIntOrNull()
                    val imdbId = obj["externals"].asObj()?.str("imdb")
                    val poster = obj["image"].asObj()?.str("medium", "original")
                    val summary = obj.str("summary")?.let { htmlTagRegex.replace(it, "").trim() }?.takeIf { it.isNotBlank() }

                    val finalGenres = if (genres.isNotEmpty() && item.primaryGenre == "Uncategorized") genres.joinToString(", ") else item.genres
                    val finalPrimary = if (genres.isNotEmpty() && item.primaryGenre == "Uncategorized") genres.first() else item.primaryGenre

                    item.copy(
                        imdbRating = item.imdbRating ?: rating,
                        imdbId = item.imdbId ?: imdbId,
                        genres = finalGenres,
                        primaryGenre = finalPrimary,
                        language = if (item.language == "Dual Audio") "Dual Audio" else (normalizeLanguage(lang) ?: item.language),
                        releaseYear = item.releaseYear ?: premieredYear,
                        posterUrl = item.posterUrl ?: poster,
                        overview = item.overview ?: summary
                    )
                }
            }
        }.getOrNull()
    }

    private fun normalizeLanguage(raw: String?): String? {
        val cleaned = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when (cleaned.lowercase()) {
            "bengali", "bangla" -> "Bangla"
            "english" -> "English"
            "hindi" -> "Hindi"
            "korean" -> "Korean"
            "tamil" -> "Tamil"
            "telugu" -> "Telugu"
            "malayalam" -> "Malayalam"
            "japanese" -> "Japanese"
            "chinese", "mandarin", "cantonese" -> "Chinese"
            "spanish" -> "Spanish"
            "turkish" -> "Turkish"
            "french" -> "French"
            "german" -> "German"
            else -> cleaned
        }
    }

    private fun mapIsoLanguage(code: String?): String? = when (code?.lowercase()) {
        "bn" -> "Bangla"
        "en" -> "English"
        "hi" -> "Hindi"
        "ko" -> "Korean"
        "ta" -> "Tamil"
        "te" -> "Telugu"
        "ml" -> "Malayalam"
        "ja" -> "Japanese"
        "zh" -> "Chinese"
        "es" -> "Spanish"
        "tr" -> "Turkish"
        "fr" -> "French"
        "de" -> "German"
        else -> null
    }

    companion object {
        private val TMDB_GENRE_MAP = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
            9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller",
            10752 to "War", 37 to "Western", 10759 to "Action", 10765 to "Sci-Fi"
        )
    }
}
