package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Enriches crawled BDIX media items with official IMDb ratings, genres, languages,
 * release years, posters, and plots using:
 * 1. OMDb API (exact IMDb rating, votes, genre, language, poster — when user supplies free key)
 * 2. TMDB API (posters, backdrops, genres, ratings — when user supplies free key)
 * 3. TVMaze API (zero-key free API for TV Series ratings, genres, language, premiere year, posters)
 */
class MetadataEnricher(private val baseClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    private val client: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    suspend fun enrich(item: MediaItemEntity, settings: AppSettings): MediaItemEntity =
        withContext(Dispatchers.IO) {
            var current = item

            // 1. OMDb API (exact IMDb rating + votes + language + genre + year + poster)
            if (settings.omdbApiKey.isNotBlank()) {
                val omdbEnriched = enrichViaOmdb(current, settings.omdbApiKey)
                if (omdbEnriched != null) {
                    current = omdbEnriched
                }
            }

            // 2. TMDB API (fallback/supplement for high-res posters, backdrops, ratings, genres)
            if (settings.tmdbApiKey.isNotBlank() && (current.posterUrl.isNullOrBlank() || current.imdbRating == null)) {
                val tmdbEnriched = enrichViaTmdb(current, settings.tmdbApiKey)
                if (tmdbEnriched != null) {
                    current = tmdbEnriched
                }
            }

            // 3. TVMaze API (free, no API key required — great for TV Series!)
            if (settings.enableTvMazeEnrichment &&
                current.mediaType == MediaType.TV_SERIES &&
                (current.imdbRating == null || current.posterUrl.isNullOrBlank() || current.primaryGenre == "Uncategorized")
            ) {
                val tvMazeEnriched = enrichViaTvMaze(current)
                if (tvMazeEnriched != null) {
                    current = tvMazeEnriched
                }
            }

            current.copy(metadataEnriched = true)
        }

    private fun enrichViaOmdb(item: MediaItemEntity, apiKey: String): MediaItemEntity? {
        return runCatching {
            val queryPart = if (!item.imdbId.isNullOrBlank()) {
                "i=${URLEncoder.encode(item.imdbId, "UTF-8")}"
            } else {
                val qTitle = URLEncoder.encode(item.title, "UTF-8")
                val yearParam = item.releaseYear?.let { "&y=$it" }.orEmpty()
                val typeParam = if (item.mediaType == MediaType.TV_SERIES) "&type=series" else "&type=movie"
                "t=$qTitle$yearParam$typeParam"
            }
            val url = "https://www.omdbapi.com/?$queryPart&apikey=${URLEncoder.encode(apiKey, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                if (obj["Response"]?.jsonPrimitive?.content != "True") return null

                val rating = obj["imdbRating"]?.jsonPrimitive?.content?.toDoubleOrNull()
                val votes = obj["imdbVotes"]?.jsonPrimitive?.content?.takeIf { it != "N/A" }
                val imdbId = obj["imdbID"]?.jsonPrimitive?.content?.takeIf { it != "N/A" }
                val genreStr = obj["Genre"]?.jsonPrimitive?.content?.takeIf { it != "N/A" }
                val langStr = obj["Language"]?.jsonPrimitive?.content?.takeIf { it != "N/A" }
                    ?.substringBefore(",")?.trim()
                val year = obj["Year"]?.jsonPrimitive?.content?.take(4)?.toIntOrNull()
                val poster = obj["Poster"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
                val plot = obj["Plot"]?.jsonPrimitive?.content?.takeIf { it != "N/A" }
                val runtime = obj["Runtime"]?.jsonPrimitive?.content
                    ?.substringBefore(" ")?.toIntOrNull()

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
        }.getOrNull()
    }

    private fun enrichViaTmdb(item: MediaItemEntity, apiKey: String): MediaItemEntity? {
        return runCatching {
            val endpoint = if (item.mediaType == MediaType.TV_SERIES) "tv" else "movie"
            val qTitle = URLEncoder.encode(item.title, "UTF-8")
            val yearQuery = item.releaseYear?.let {
                if (endpoint == "tv") "&first_air_date_year=$it" else "&year=$it"
            }.orEmpty()
            val url = "https://api.themoviedb.org/3/search/$endpoint?query=$qTitle$yearQuery&api_key=${URLEncoder.encode(apiKey, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val results = json.parseToJsonElement(resp.body?.string().orEmpty())
                    .jsonObject["results"]?.jsonArray
                val first = results?.firstOrNull()?.jsonObject ?: return null

                val voteAvg = first["vote_average"]?.jsonPrimitive?.doubleOrNull
                    ?.takeIf { it > 0.0 }?.let { Math.round(it * 10.0) / 10.0 }
                val posterPath = first["poster_path"]?.jsonPrimitive?.content
                    ?.takeIf { it.startsWith("/") }
                val backdropPath = first["backdrop_path"]?.jsonPrimitive?.content
                    ?.takeIf { it.startsWith("/") }
                val overview = first["overview"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                val dateField = if (endpoint == "tv") "first_air_date" else "release_date"
                val year = first[dateField]?.jsonPrimitive?.content?.take(4)?.toIntOrNull()
                val origLangCode = first["original_language"]?.jsonPrimitive?.content
                val genreIds = first["genre_ids"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()
                val mappedGenres = genreIds.mapNotNull { TMDB_GENRE_MAP[it] }.distinct()

                val finalGenres = if (mappedGenres.isNotEmpty() && item.primaryGenre == "Uncategorized") {
                    mappedGenres.joinToString(", ")
                } else item.genres
                val finalPrimary = if (mappedGenres.isNotEmpty() && item.primaryGenre == "Uncategorized") {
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
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val rating = obj["rating"]?.jsonObject?.get("average")?.jsonPrimitive?.doubleOrNull
                val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                val lang = obj["language"]?.jsonPrimitive?.content
                val premieredYear = obj["premiered"]?.jsonPrimitive?.content?.take(4)?.toIntOrNull()
                val imdbId = obj["externals"]?.jsonObject?.get("imdb")?.jsonPrimitive?.content
                val poster = obj["image"]?.jsonObject?.get("medium")?.jsonPrimitive?.content
                    ?: obj["image"]?.jsonObject?.get("original")?.jsonPrimitive?.content
                val summary = obj["summary"]?.jsonPrimitive?.content
                    ?.replace(Regex("<[^>]*>"), "")?.trim()

                val finalGenres = if (genres.isNotEmpty()) genres.joinToString(", ") else item.genres
                val finalPrimary = genres.firstOrNull() ?: item.primaryGenre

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
