package com.ytmalarm.app.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val isEnabled: Boolean = true,
    val repeatDaysBitmask: Int = 0,
    val durationMinutes: Int = DEFAULT_DURATION_MINUTES,
    val playlistId: String? = null,
    val playlistTitle: String? = null,
    val shufflePlaylist: Boolean = true,
    val createdAtEpochMs: Long = 0L,
) {
    companion object {
        const val DEFAULT_DURATION_MINUTES = 5
        const val MIN_DURATION_MINUTES = 1
        const val MAX_DURATION_MINUTES = 120
    }
}
