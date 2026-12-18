package com.ytmalarm.app.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_playlists")
data class CachedPlaylistEntity(
    @PrimaryKey
    val playlistId: String,
    val title: String,
    val trackCount: Int,
    val thumbnailUrl: String? = null,
    val lastSyncedEpochMs: Long,
)
