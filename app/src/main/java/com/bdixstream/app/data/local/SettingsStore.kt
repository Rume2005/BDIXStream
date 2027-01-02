package com.bdixstream.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.SubtitleBackgroundColor
import com.bdixstream.app.data.model.SubtitleSizePreset
import com.bdixstream.app.data.model.SubtitleTextColorOption
import com.bdixstream.app.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "bdix_settings")

class SettingsStore(private val context: Context) {
    private object Keys {
        val OMDB_API_KEY = stringPreferencesKey("omdb_api_key")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val ENABLE_TVMAZE = booleanPreferencesKey("enable_tvmaze")
        val AUTO_CONNECT_LOWEST_LATENCY = booleanPreferencesKey("auto_connect_lowest_latency")
        val ACTIVE_SERVER_ID = stringPreferencesKey("active_server_id")
        val PROBE_TIMEOUT_MS = intPreferencesKey("probe_timeout_ms")
        val MAX_CRAWL_DEPTH = intPreferencesKey("max_crawl_depth")
        val MAX_ITEMS_PER_SERVER = intPreferencesKey("max_items_per_server")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val PREFERRED_REFRESH_RATE_HZ = intPreferencesKey("preferred_refresh_rate_hz")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED_PITCH_BLACK = booleanPreferencesKey("amoled_pitch_black")
        val DYNAMIC_THEME_ENABLED = booleanPreferencesKey("dynamic_theme_enabled")
        val DYNAMIC_COLOR_OPTION = stringPreferencesKey("dynamic_color_option")
        val DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        val DOWNLOAD_FOLDER_LABEL = stringPreferencesKey("download_folder_label")
        val SUBTITLE_TEXT_COLOR = stringPreferencesKey("subtitle_text_color")
        val SUBTITLE_BG_COLOR = stringPreferencesKey("subtitle_bg_color")
        val SUBTITLE_BG_TRANSPARENCY_PCT = floatPreferencesKey("subtitle_bg_transparency_pct")
        val SUBTITLE_SIZE_PRESET = stringPreferencesKey("subtitle_size_preset")
        val SUBTITLE_EDGE_SHADOW = booleanPreferencesKey("subtitle_edge_shadow")
        val SUBTITLE_BOTTOM_PCT = floatPreferencesKey("subtitle_bottom_pct")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val themeMode = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrNull()
        } ?: ThemeMode.DARK
        val dynamicColor = prefs[Keys.DYNAMIC_COLOR_OPTION]?.let { raw ->
            runCatching { DynamicColorSchemeOption.valueOf(raw) }.getOrNull()
        } ?: DynamicColorSchemeOption.CRIMSON_CINEMA
        val subTextColor = prefs[Keys.SUBTITLE_TEXT_COLOR]?.let { raw ->
            runCatching { SubtitleTextColorOption.valueOf(raw) }.getOrNull()
        } ?: SubtitleTextColorOption.WHITE
        val subBgColor = prefs[Keys.SUBTITLE_BG_COLOR]?.let { raw ->
            runCatching { SubtitleBackgroundColor.valueOf(raw) }.getOrNull()
        } ?: SubtitleBackgroundColor.BLACK
        val subSizePreset = prefs[Keys.SUBTITLE_SIZE_PRESET]?.let { raw ->
            runCatching { SubtitleSizePreset.valueOf(raw) }.getOrNull()
        } ?: SubtitleSizePreset.M

        AppSettings(
            omdbApiKey = prefs[Keys.OMDB_API_KEY] ?: "",
            tmdbApiKey = prefs[Keys.TMDB_API_KEY] ?: "",
            enableTvMazeEnrichment = prefs[Keys.ENABLE_TVMAZE] ?: true,
            autoConnectLowestLatency = prefs[Keys.AUTO_CONNECT_LOWEST_LATENCY] ?: false,
            activeServerId = prefs[Keys.ACTIVE_SERVER_ID] ?: "",
            probeTimeoutMs = prefs[Keys.PROBE_TIMEOUT_MS] ?: 2200,
            maxCrawlDepth = prefs[Keys.MAX_CRAWL_DEPTH] ?: 3,
            maxItemsPerServer = prefs[Keys.MAX_ITEMS_PER_SERVER] ?: 200,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f,
            preferredRefreshRateHz = prefs[Keys.PREFERRED_REFRESH_RATE_HZ] ?: 0,
            themeMode = themeMode,
            amoledPitchBlack = prefs[Keys.AMOLED_PITCH_BLACK] ?: false,
            dynamicThemeEnabled = prefs[Keys.DYNAMIC_THEME_ENABLED] ?: false,
            dynamicColorOption = dynamicColor,
            downloadTreeUri = prefs[Keys.DOWNLOAD_TREE_URI] ?: "",
            downloadFolderLabel = prefs[Keys.DOWNLOAD_FOLDER_LABEL] ?: "",
            subtitleTextColor = subTextColor,
            subtitleBackgroundColor = subBgColor,
            subtitleBackgroundTransparencyPct = (prefs[Keys.SUBTITLE_BG_TRANSPARENCY_PCT] ?: 50f).coerceIn(0f, 100f),
            subtitleSizePreset = subSizePreset,
            subtitleEdgeShadow = prefs[Keys.SUBTITLE_EDGE_SHADOW] ?: true,
            subtitleBottomPct = (prefs[Keys.SUBTITLE_BOTTOM_PCT] ?: 8f).coerceIn(0f, 100f)
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = getSettings()
        val updated = transform(current)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.OMDB_API_KEY] = updated.omdbApiKey.trim()
            prefs[Keys.TMDB_API_KEY] = updated.tmdbApiKey.trim()
            prefs[Keys.ENABLE_TVMAZE] = updated.enableTvMazeEnrichment
            prefs[Keys.AUTO_CONNECT_LOWEST_LATENCY] = updated.autoConnectLowestLatency
            prefs[Keys.ACTIVE_SERVER_ID] = updated.activeServerId
            prefs[Keys.PROBE_TIMEOUT_MS] = updated.probeTimeoutMs.coerceIn(1000, 8000)
            prefs[Keys.MAX_CRAWL_DEPTH] = updated.maxCrawlDepth.coerceIn(1, 5)
            prefs[Keys.MAX_ITEMS_PER_SERVER] = updated.maxItemsPerServer.coerceIn(50, 800)
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = updated.defaultPlaybackSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.PREFERRED_REFRESH_RATE_HZ] = updated.preferredRefreshRateHz.coerceIn(0, 144)
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.AMOLED_PITCH_BLACK] = updated.amoledPitchBlack
            prefs[Keys.DYNAMIC_THEME_ENABLED] = updated.dynamicThemeEnabled
            prefs[Keys.DYNAMIC_COLOR_OPTION] = updated.dynamicColorOption.name
            prefs[Keys.DOWNLOAD_TREE_URI] = updated.downloadTreeUri
            prefs[Keys.DOWNLOAD_FOLDER_LABEL] = updated.downloadFolderLabel
            prefs[Keys.SUBTITLE_TEXT_COLOR] = updated.subtitleTextColor.name
            prefs[Keys.SUBTITLE_BG_COLOR] = updated.subtitleBackgroundColor.name
            prefs[Keys.SUBTITLE_BG_TRANSPARENCY_PCT] = updated.subtitleBackgroundTransparencyPct.coerceIn(0f, 100f)
            prefs[Keys.SUBTITLE_SIZE_PRESET] = updated.subtitleSizePreset.name
            prefs[Keys.SUBTITLE_EDGE_SHADOW] = updated.subtitleEdgeShadow
            prefs[Keys.SUBTITLE_BOTTOM_PCT] = updated.subtitleBottomPct.coerceIn(0f, 100f)
        }
    }
}
