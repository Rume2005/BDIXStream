package com.bdixstream.app.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class ServerProtocol(val displayName: String) {
    CIRCLEFTP_API("CircleFTP API"),
    H5AI_INDEX("h5ai Index"),
    HTTP_DIRECTORY("HTTP Directory"),
    EMBY_JELLYFIN("Emby / Jellyfin"),
    FTP_NATIVE("Native FTP"),
    HTML_PORTAL("Web Portal"),
    UNKNOWN("Auto-Detect")
}

@Serializable
enum class ServerStatus(val label: String) {
    UNKNOWN("Not Checked"),
    PROBING("Scanning..."),
    ONLINE("Connected"),
    OFFLINE("Unreachable"),
    AUTH_REQUIRED("Login Required"),
    ERROR("Error")
}

@Serializable
enum class MediaType(val label: String) {
    MOVIE("Movie"),
    TV_SERIES("TV Series"),
    TV_SHOW("TV Show")
}

@Immutable
@Serializable
data class ExternalTrack(
    val label: String,
    val language: String,
    val url: String,
    val mimeType: String
)

enum class SortOption(val label: String, val shortLabel: String) {
    IMDB_RATING_DESC("IMDb Rating (High → Low)", "IMDb ↓"),
    IMDB_RATING_ASC("IMDb Rating (Low → High)", "IMDb ↑"),
    YEAR_DESC("Release Year (Newest First)", "Year ↓"),
    YEAR_ASC("Release Year (Oldest First)", "Year ↑"),
    LANGUAGE_ASC("Language (A → Z)", "Language"),
    GENRE_ASC("Genre (A → Z)", "Genre"),
    TITLE_ASC("Title (A → Z)", "Title A–Z"),
    TITLE_DESC("Title (Z → A)", "Title Z–A"),
    RECENTLY_ADDED("Recently Synced", "Recent")
}

@Immutable
data class LibraryFilter(
    val mediaType: MediaType? = null,
    val selectedLanguages: Set<String> = emptySet(),
    val selectedGenres: Set<String> = emptySet(),
    val selectedYear: Int? = null,
    val minYear: Int? = null,
    val maxYear: Int? = null,
    val minImdbRating: Double? = null,
    val serverId: String? = null,
    val favoritesOnly: Boolean = false,
    val query: String = "",
    val sortBy: SortOption = SortOption.RECENTLY_ADDED
) {
    val activeFilterCount: Int
        get() = listOf(
            selectedLanguages.isNotEmpty(),
            selectedGenres.isNotEmpty(),
            selectedYear != null || minYear != null || maxYear != null,
            minImdbRating != null,
            serverId != null,
            favoritesOnly
        ).count { it }
}

@Immutable
data class NetworkDiagnostics(
    val connectionType: String = "Checking...",
    val localIp: String = "—",
    val publicIp: String? = null,
    val ispName: String? = null,
    val city: String? = null,
    val country: String? = null,
    val asn: String? = null,
    val isBangladeshIp: Boolean = false,
    val checkedAt: Long = 0L
)

@Immutable
data class CrawlProgress(
    val serverId: String,
    val serverName: String,
    val currentDirectory: String,
    val directoriesScanned: Int,
    val videosFound: Int,
    val isFinished: Boolean = false,
    val errorMessage: String? = null
)

@Immutable
data class EnrichProgress(
    val processed: Int,
    val total: Int,
    val currentTitle: String,
    val isFinished: Boolean = false
)

@Immutable
data class AppSettings(
    val omdbApiKey: String = "",
    val tmdbApiKey: String = "",
    val enableTvMazeEnrichment: Boolean = true,
    val autoConnectLowestLatency: Boolean = true,
    val activeServerId: String = "",
    val probeTimeoutMs: Int = 2200,
    val maxCrawlDepth: Int = 3,
    val maxItemsPerServer: Int = 200,
    val defaultPlaybackSpeed: Float = 1.0f
)
