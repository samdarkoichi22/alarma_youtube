package com.ytmalarm.app.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM cached_playlists ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CachedPlaylistEntity>>

    @Query("SELECT * FROM cached_playlists ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAll(): List<CachedPlaylistEntity>

    @Query("SELECT * FROM cached_playlists WHERE playlistId = :playlistId")
    suspend fun getById(playlistId: String): CachedPlaylistEntity?

    @Upsert
    suspend fun upsertAll(playlists: List<CachedPlaylistEntity>)

    @Query("DELETE FROM cached_playlists")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(playlists: List<CachedPlaylistEntity>) {
        clearAll()
        upsertAll(playlists)
    }
}
