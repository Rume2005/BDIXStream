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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "bdix_settings")

class SettingsStore(private val context: Context) {
    private object Keys {
        val OMDB_API_KEY = stringPreferencesKey("omdb_api_key")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val ENABLE_TVMAZE = booleanPreferencesKey("enable_tvmaze")
        val ENABLE_DEMO_SERVER = booleanPreferencesKey("enable_demo_server")
        val AUTO_CONNECT_LOWEST_LATENCY = booleanPreferencesKey("auto_connect_lowest_latency")
        val ACTIVE_SERVER_ID = stringPreferencesKey("active_server_id")
        val PROBE_TIMEOUT_MS = intPreferencesKey("probe_timeout_ms")
        val MAX_CRAWL_DEPTH = intPreferencesKey("max_crawl_depth")
        val MAX_ITEMS_PER_SERVER = intPreferencesKey("max_items_per_server")
        val PREFER_EXTERNAL_PLAYER = booleanPreferencesKey("prefer_external_player")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            omdbApiKey = prefs[Keys.OMDB_API_KEY] ?: "",
            tmdbApiKey = prefs[Keys.TMDB_API_KEY] ?: "",
            enableTvMazeEnrichment = prefs[Keys.ENABLE_TVMAZE] ?: true,
            enableDemoServer = prefs[Keys.ENABLE_DEMO_SERVER] ?: true,
            autoConnectLowestLatency = prefs[Keys.AUTO_CONNECT_LOWEST_LATENCY] ?: true,
            activeServerId = prefs[Keys.ACTIVE_SERVER_ID] ?: "",
            probeTimeoutMs = prefs[Keys.PROBE_TIMEOUT_MS] ?: 2200,
            maxCrawlDepth = prefs[Keys.MAX_CRAWL_DEPTH] ?: 3,
            maxItemsPerServer = prefs[Keys.MAX_ITEMS_PER_SERVER] ?: 180,
            preferExternalPlayer = prefs[Keys.PREFER_EXTERNAL_PLAYER] ?: false,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f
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
            prefs[Keys.ENABLE_DEMO_SERVER] = updated.enableDemoServer
            prefs[Keys.AUTO_CONNECT_LOWEST_LATENCY] = updated.autoConnectLowestLatency
            prefs[Keys.ACTIVE_SERVER_ID] = updated.activeServerId
            prefs[Keys.PROBE_TIMEOUT_MS] = updated.probeTimeoutMs.coerceIn(1000, 8000)
            prefs[Keys.MAX_CRAWL_DEPTH] = updated.maxCrawlDepth.coerceIn(1, 5)
            prefs[Keys.MAX_ITEMS_PER_SERVER] = updated.maxItemsPerServer.coerceIn(50, 800)
            prefs[Keys.PREFER_EXTERNAL_PLAYER] = updated.preferExternalPlayer
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = updated.defaultPlaybackSpeed.coerceIn(0.5f, 2.0f)
        }
    }
}
