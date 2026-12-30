package com.bdixstream.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        BdixServerEntity::class,
        MediaItemEntity::class,
        EpisodeEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(BdixTypeConverters::class)
abstract class BdixDatabase : RoomDatabase() {
    abstract fun serverDao(): BdixServerDao
    abstract fun mediaDao(): MediaItemDao
    abstract fun episodeDao(): EpisodeDao

    companion object {
        @Volatile
        private var INSTANCE: BdixDatabase? = null

        fun getInstance(context: Context): BdixDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BdixDatabase::class.java,
                    "bdix_stream.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
