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
    YEAR("Release Year", "Year"),
    TITLE("Title", "Title"),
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
    val serverId: String? = null,
    val favoritesOnly: Boolean = false,
    val query: String = "",
    val sortBy: SortOption = SortOption.YEAR,
    val sortAscending: Boolean = false
) {
    val activeFilterCount: Int
        get() = listOf(
            selectedLanguages.isNotEmpty(),
            selectedGenres.isNotEmpty(),
            selectedYear != null || minYear != null || maxYear != null,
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

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
enum class DynamicColorSchemeOption(
    val label: String,
    val primaryHex: Long,
    val softHex: Long,
    val accentHex: Long
) {
    CRIMSON_CINEMA("Crimson & Gold", 0xFFE50914, 0xFFFF3B5C, 0xFFF5C518),
    OCEAN_SAPPHIRE("Ocean & Cyan", 0xFF2563EB, 0xFF60A5FA, 0xFF06B6D4),
    EMERALD_PULSE("Emerald & Mint", 0xFF059669, 0xFF34D399, 0xFF2DD4BF),
    ROYAL_AMETHYST("Amethyst & Pink", 0xFF7C3AED, 0xFFA78BFA, 0xFFEC4899),
    SUNSET_BLAZE("Sunset & Amber", 0xFFEA580C, 0xFFFB923C, 0xFFF59E0B),
    ROSE_CORAL("Rose & Coral", 0xFFE11D48, 0xFFFB7185, 0xFFFDA4AF),
    WALLPAPER("Material You", 0xFF3B82F6, 0xFF60A5FA, 0xFF10B981)
}

@Serializable
enum class SubtitleBackgroundColor(
    val label: String,
    val rgbColor: Int
) {
    BLACK("Black", 0x000000),
    WHITE("White", 0xFFFFFF);

    /**
     * Converts this background color with [transparencyPct] (`0f` = solid opaque, `100f` = completely clear)
     * into an Android ARGB color integer.
     */
    fun toArgb(transparencyPct: Float): Int {
        val clamped = transparencyPct.coerceIn(0f, 100f)
        val alpha = kotlin.math.round((1f - clamped / 100f) * 255f).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (rgbColor and 0x00FFFFFF)
    }

    /** Automatically pairs Black background -> White text, White background -> Black text. */
    fun pairedTextColor(): SubtitleTextColorOption = when (this) {
        BLACK -> SubtitleTextColorOption.WHITE
        WHITE -> SubtitleTextColorOption.BLACK
    }
}

@Serializable
enum class SubtitleSizePreset(
    val label: String,
    val scale: Float
) {
    S("S", 0.75f),
    M("M", 1.00f),
    L("L", 1.25f),
    XL("XL", 1.55f),
    XXL("XXL", 1.90f)
}

@Serializable
enum class SubtitleTextColorOption(
    val label: String,
    val argbColor: Int
) {
    WHITE("White", 0xFFFFFFFF.toInt()),
    BLACK("Black", 0xFF000000.toInt()),
    YELLOW("Yellow", 0xFFFFD600.toInt()),
    CYAN("Cyan", 0xFF00E5FF.toInt()),
    GREEN("Green", 0xFF4ADE80.toInt()),
    ORANGE("Orange", 0xFFFF8A3D.toInt())
}

@Immutable
data class AppSettings(
    val omdbApiKey: String = "",
    val tmdbApiKey: String = "",
    val enableTvMazeEnrichment: Boolean = true,
    val autoConnectLowestLatency: Boolean = false,
    val activeServerId: String = "",
    val probeTimeoutMs: Int = 2200,
    val maxCrawlDepth: Int = 3,
    val maxItemsPerServer: Int = 200,
    val defaultPlaybackSpeed: Float = 1.0f,
    /** 0 = Auto (Max supported up to 144Hz); otherwise target Hz (60, 90, 120, 144) */
    val preferredRefreshRateHz: Int = 0,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val amoledPitchBlack: Boolean = false,
    val dynamicThemeEnabled: Boolean = false,
    val dynamicColorOption: DynamicColorSchemeOption = DynamicColorSchemeOption.CRIMSON_CINEMA,
    /** Persisted SAF tree URI selected by the user for direct CircleFTP downloads */
    val downloadTreeUri: String = "",
    val downloadFolderLabel: String = "",
    /** Persisted Subtitle Styling preferences */
    val subtitleTextColor: SubtitleTextColorOption = SubtitleTextColorOption.WHITE,
    val subtitleBackgroundColor: SubtitleBackgroundColor = SubtitleBackgroundColor.BLACK,
    /** 0% = solid opaque background, 100% = fully transparent/clear */
    val subtitleBackgroundTransparencyPct: Float = 50f,
    val subtitleSizePreset: SubtitleSizePreset = SubtitleSizePreset.M,
    val subtitleEdgeShadow: Boolean = true,
    val subtitleBottomPct: Float = 8f
)

enum class DownloadStatus(val label: String) {
    RESOLVING("Connecting..."),
    DOWNLOADING("Downloading"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

@Immutable
data class DownloadTask(
    val id: String,
    val title: String,
    val fileName: String,
    val sourceUrl: String,
    val destinationLabel: String,
    val savedUri: String? = null,
    val status: DownloadStatus = DownloadStatus.RESOLVING,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null,
    val startedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}
