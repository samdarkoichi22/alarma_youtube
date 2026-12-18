package com.ytmalarm.app.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.ytmalarm.app.core.database.dao.AlarmDao
import com.ytmalarm.app.core.database.dao.PlaylistDao
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity

@Database(
    entities = [
        AlarmEntity::class,
        CachedPlaylistEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun alarmDao(): AlarmDao

    abstract fun playlistDao(): PlaylistDao

    companion object {
        const val DATABASE_NAME = "ytmalarm.db"
    }
}
