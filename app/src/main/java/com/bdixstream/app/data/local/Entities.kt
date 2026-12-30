package com.bdixstream.app.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import kotlinx.serialization.json.Json

@Immutable
@Entity(tableName = "bdix_servers")
data class BdixServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val ispHint: String = "BDIX Peered ISP",
    val protocol: ServerProtocol = ServerProtocol.UNKNOWN,
    val status: ServerStatus = ServerStatus.UNKNOWN,
    val latencyMs: Long? = null,
    val resolvedIp: String? = null,
    val serverSoftware: String? = null,
    val serverBanner: String? = null,
    val rootDirectoriesJson: String = "[]",
    val username: String? = null,
    val password: String? = null,
    val apiToken: String? = null,
    val embyUserId: String? = null,
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val isEnabled: Boolean = true,
    val isCustom: Boolean = false,
    val lastCheckedAt: Long? = null,
    val lastSyncedAt: Long? = null,
    val lastError: String? = null
)

@Immutable
@Entity(
    tableName = "media_items",
    indices = [
        Index("serverId"),
        Index("mediaType"),
        Index("language"),
        Index("primaryGenre"),
        Index("releaseYear"),
        Index("imdbRating")
    ]
)
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val serverId: String,
    val serverName: String,
    val title: String,
    val originalFileName: String,
    val mediaType: MediaType,
    val streamUrl: String,
    val folderUrl: String,
    val remotePostId: String? = null,
    val subtitleUrl: String? = null,
    val subtitleTracksJson: String = "[]",
    val audioTracksJson: String = "[]",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val language: String = "Unknown",
    val genres: String = "Uncategorized",
    val primaryGenre: String = "Uncategorized",
    val releaseYear: Int? = null,
    val imdbRating: Double? = null,
    val imdbId: String? = null,
    val imdbVotes: String? = null,
    val overview: String? = null,
    val quality: String? = null,
    val fileSizeBytes: Long? = null,
    val runtimeMinutes: Int? = null,
    val seasonCount: Int = 0,
    val episodeCount: Int = 0,
    val isFavorite: Boolean = false,
    val isWatchLater: Boolean = false,
    val watchLaterAddedAt: Long? = null,
    val metadataEnriched: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long? = null,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    fun genreList(): List<String> =
        genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun subtitleTracks(): List<ExternalTrack> =
        runCatching { TRACK_JSON.decodeFromString<List<ExternalTrack>>(subtitleTracksJson) }.getOrDefault(emptyList())

    fun audioTracks(): List<ExternalTrack> =
        runCatching { TRACK_JSON.decodeFromString<List<ExternalTrack>>(audioTracksJson) }.getOrDefault(emptyList())

    val watchProgressFraction: Float
        get() = if (durationMs > 0L && lastPositionMs > 0L) {
            (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

@Immutable
@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaItemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("mediaItemId"),
        Index("serverId")
    ]
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val mediaItemId: String,
    val serverId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val streamUrl: String,
    val subtitleUrl: String? = null,
    val subtitleTracksJson: String = "[]",
    val audioTracksJson: String = "[]",
    val fileName: String,
    val quality: String? = null,
    val fileSizeBytes: Long? = null,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    fun subtitleTracks(): List<ExternalTrack> =
        runCatching { TRACK_JSON.decodeFromString<List<ExternalTrack>>(subtitleTracksJson) }.getOrDefault(emptyList())

    fun audioTracks(): List<ExternalTrack> =
        runCatching { TRACK_JSON.decodeFromString<List<ExternalTrack>>(audioTracksJson) }.getOrDefault(emptyList())

    val episodeCode: String
        get() = "S%02dE%02d".format(seasonNumber, episodeNumber)

    val progressFraction: Float
        get() = if (durationMs > 0L && lastPositionMs > 0L) {
            (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

private val TRACK_JSON = Json { ignoreUnknownKeys = true }
