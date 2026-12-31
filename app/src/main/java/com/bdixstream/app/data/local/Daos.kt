package com.bdixstream.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.Update
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import kotlinx.coroutines.flow.Flow

class BdixTypeConverters {
    @TypeConverter
    fun fromServerProtocol(value: ServerProtocol): String = value.name

    @TypeConverter
    fun toServerProtocol(value: String): ServerProtocol =
        runCatching { ServerProtocol.valueOf(value) }.getOrDefault(ServerProtocol.UNKNOWN)

    @TypeConverter
    fun fromServerStatus(value: ServerStatus): String = value.name

    @TypeConverter
    fun toServerStatus(value: String): ServerStatus =
        runCatching { ServerStatus.valueOf(value) }.getOrDefault(ServerStatus.UNKNOWN)

    @TypeConverter
    fun fromMediaType(value: MediaType): String = value.name

    @TypeConverter
    fun toMediaType(value: String): MediaType =
        runCatching { MediaType.valueOf(value) }.getOrDefault(MediaType.MOVIE)
}

@Dao
interface BdixServerDao {
    @Query("SELECT * FROM bdix_servers ORDER BY CASE status WHEN 'ONLINE' THEN 0 WHEN 'PROBING' THEN 1 WHEN 'AUTH_REQUIRED' THEN 2 WHEN 'UNKNOWN' THEN 3 ELSE 4 END, COALESCE(latencyMs, 999999) ASC, name ASC")
    fun observeAllServers(): Flow<List<BdixServerEntity>>

    @Query("SELECT * FROM bdix_servers")
    suspend fun getAllServers(): List<BdixServerEntity>

    @Query("SELECT * FROM bdix_servers WHERE id = :id LIMIT 1")
    suspend fun getServerById(id: String): BdixServerEntity?

    @Query("SELECT * FROM bdix_servers WHERE status = 'ONLINE' AND isEnabled = 1 ORDER BY COALESCE(latencyMs, 999999) ASC")
    suspend fun getOnlineServers(): List<BdixServerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServer(server: BdixServerEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertServersIgnore(servers: List<BdixServerEntity>)

    @Update
    suspend fun updateServer(server: BdixServerEntity)

    @Query("DELETE FROM bdix_servers WHERE id = :serverId")
    suspend fun deleteServer(serverId: String)

    @Query("UPDATE bdix_servers SET movieCount = :movies, seriesCount = :series, lastSyncedAt = :syncedAt, lastError = NULL WHERE id = :serverId")
    suspend fun updateServerCounts(serverId: String, movies: Int, series: Int, syncedAt: Long)

    @Query("UPDATE bdix_servers SET lastError = :error WHERE id = :serverId")
    suspend fun updateServerSyncError(serverId: String, error: String?)
}

@Dao
interface MediaItemDao {
    @Query(
        """
        SELECT * FROM media_items
        WHERE remotePostId IS NOT NULL
          AND remotePostId != ''
          AND remotePostId NOT LIKE 'dir:%'
          AND remotePostId NOT LIKE 'dlhist:%'
          AND streamUrl NOT LIKE 'circleftp://%'
        ORDER BY addedAt DESC, COALESCE(imdbRating, 0.0) DESC, title ASC
        """
    )
    fun observeAllMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE lastPlayedAt IS NOT NULL AND lastPositionMs > 0 ORDER BY lastPlayedAt DESC LIMIT 15")
    fun observeContinueWatching(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 60")
    fun observeWatchHistory(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isWatchLater = 1 ORDER BY COALESCE(watchLaterAddedAt, addedAt) DESC")
    fun observeWatchLater(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isFavorite = 1 ORDER BY addedAt DESC, title ASC")
    fun observeLikedContent(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    fun observeMediaById(id: String): Flow<MediaItemEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getMediaById(id: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE metadataEnriched = 0 AND remotePostId IS NOT NULL AND remotePostId NOT LIKE 'dlhist:%' ORDER BY addedAt DESC LIMIT :limit")
    suspend fun getUnenrichedMedia(limit: Int): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE (posterUrl IS NULL OR posterUrl = '') AND remotePostId IS NOT NULL AND remotePostId NOT LIKE 'dlhist:%' ORDER BY COALESCE(imdbRating, 0.0) DESC, addedAt DESC LIMIT :limit")
    suspend fun getMediaMissingPosters(limit: Int): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE serverId = :serverId AND remotePostId IS NOT NULL AND remotePostId NOT LIKE 'dlhist:%'")
    suspend fun getMediaByServer(serverId: String): List<MediaItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Update
    suspend fun updateItem(item: MediaItemEntity)

    @Query("UPDATE media_items SET isFavorite = :favorite WHERE id = :mediaId")
    suspend fun setFavorite(mediaId: String, favorite: Boolean)

    @Query("UPDATE media_items SET isWatchLater = :watchLater, watchLaterAddedAt = :addedAt WHERE id = :mediaId")
    suspend fun setWatchLater(mediaId: String, watchLater: Boolean, addedAt: Long?)

    @Query("UPDATE media_items SET lastPlayedAt = NULL, lastPositionMs = 0, durationMs = 0")
    suspend fun clearWatchHistory()

    @Query("DELETE FROM media_items WHERE remotePostId LIKE 'dlhist:%'")
    suspend fun clearDirectLinkHistoryItems()

    @Query("UPDATE media_items SET lastPlayedAt = :playedAt, lastPositionMs = :positionMs, durationMs = :durationMs WHERE id = :mediaId")
    suspend fun updatePlaybackProgress(mediaId: String, playedAt: Long, positionMs: Long, durationMs: Long)

    @Query(
        """
        DELETE FROM media_items
        WHERE (remotePostId IS NULL OR remotePostId = '' OR remotePostId LIKE 'dir:%' OR streamUrl LIKE 'circleftp://%' OR streamUrl LIKE '%/')
          AND (remotePostId IS NULL OR remotePostId NOT LIKE 'dlhist:%')
        """
    )
    suspend fun purgeNonApiCatalogItems()

    @Query(
        """
        SELECT COUNT(*) FROM media_items
        WHERE remotePostId IS NOT NULL
          AND remotePostId != ''
          AND remotePostId NOT LIKE 'dir:%'
          AND remotePostId NOT LIKE 'dlhist:%'
          AND streamUrl NOT LIKE 'circleftp://%'
        """
    )
    suspend fun countLiveApiItems(): Int

    @Query("DELETE FROM media_items WHERE serverId = :serverId")
    suspend fun deleteByServer(serverId: String)

    @Query("DELETE FROM media_items WHERE remotePostId IS NULL OR remotePostId NOT LIKE 'dlhist:%'")
    suspend fun clearAllCatalogMedia()

    @Query("DELETE FROM media_items")
    suspend fun clearAllMedia()
}

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes WHERE mediaItemId = :mediaItemId ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeEpisodesForSeries(mediaItemId: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE mediaItemId = :mediaItemId ORDER BY seasonNumber ASC, episodeNumber ASC")
    suspend fun getEpisodesForSeries(mediaItemId: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
    suspend fun getEpisodeById(episodeId: String): EpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(episodes: List<EpisodeEntity>)

    @Query("UPDATE episodes SET lastPositionMs = :positionMs, durationMs = :durationMs WHERE id = :episodeId")
    suspend fun updateEpisodeProgress(episodeId: String, positionMs: Long, durationMs: Long)

    @Query("DELETE FROM episodes WHERE mediaItemId = :mediaItemId")
    suspend fun deleteByMedia(mediaItemId: String)

    @Query("DELETE FROM episodes WHERE serverId = :serverId")
    suspend fun deleteByServer(serverId: String)
}
