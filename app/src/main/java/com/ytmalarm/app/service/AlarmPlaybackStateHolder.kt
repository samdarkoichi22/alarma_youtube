package com.ytmalarm.app.service

import com.ytmalarm.app.core.database.entity.AlarmEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AlarmRingingState {
    data object Idle : AlarmRingingState

    data class Active(
        val sessionId: Long,
        val alarmId: Long,
        val label: String,
        val durationMinutes: Int,
        val remainingMillis: Long,
        val totalDurationMillis: Long,
        val isFallbackMode: Boolean,
        val isFadingOut: Boolean,
        val playlistTitle: String? = null,
        val trackTitle: String? = null,
        val trackArtist: String? = null,
        val trackArtworkUrl: String? = null,
    ) : AlarmRingingState {
        val progress: Float
            get() = if (totalDurationMillis <= 0L) {
                0f
            } else {
                (remainingMillis.toFloat() / totalDurationMillis.toFloat()).coerceIn(0f, 1f)
            }
    }
}

/**
 * Single source of truth for the currently ringing alarm UI state.
 * Owned and mutated exclusively by [AlarmPlaybackService]; observed by UI surfaces.
 */
@Singleton
class AlarmPlaybackStateHolder @Inject constructor() {

    private val sessionIdGenerator = AtomicLong(0L)
    private val _state = MutableStateFlow<AlarmRingingState>(AlarmRingingState.Idle)
    val state: StateFlow<AlarmRingingState> = _state.asStateFlow()

    fun startSession(
        alarmId: Long,
        label: String,
        durationMinutes: Int,
        isFallbackMode: Boolean,
        playlistTitle: String? = null,
    ): Long {
        val safeMinutes = durationMinutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        val totalMs = safeMinutes * 60_000L
        val sessionId = sessionIdGenerator.incrementAndGet()
        _state.value = AlarmRingingState.Active(
            sessionId = sessionId,
            alarmId = alarmId,
            label = label,
            durationMinutes = safeMinutes,
            remainingMillis = totalMs,
            totalDurationMillis = totalMs,
            isFallbackMode = isFallbackMode,
            isFadingOut = false,
            playlistTitle = playlistTitle,
        )
        return sessionId
    }

    fun updateAlarmMetadata(
        sessionId: Long,
        label: String,
        durationMinutes: Int,
        playlistTitle: String? = null,
    ) {
        val safeMinutes = durationMinutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        val totalMs = safeMinutes * 60_000L
        _state.update { current ->
            if (current is AlarmRingingState.Active && current.sessionId == sessionId) {
                current.copy(
                    label = label,
                    durationMinutes = safeMinutes,
                    remainingMillis = totalMs,
                    totalDurationMillis = totalMs,
                    playlistTitle = playlistTitle,
                )
            } else {
                current
            }
        }
    }

    fun updateRemaining(sessionId: Long, remainingMillis: Long) {
        val safeRemaining = remainingMillis.coerceAtLeast(0L)
        _state.update { current ->
            if (current is AlarmRingingState.Active && current.sessionId == sessionId) {
                current.copy(remainingMillis = safeRemaining)
            } else {
                current
            }
        }
    }

    fun markFadingOut(sessionId: Long) {
        _state.update { current ->
            if (current is AlarmRingingState.Active && current.sessionId == sessionId) {
                current.copy(
                    remainingMillis = 0L,
                    isFadingOut = true,
                )
            } else {
                current
            }
        }
    }

    fun clearSession(sessionId: Long) {
        _state.update { current ->
            if (current is AlarmRingingState.Active && current.sessionId == sessionId) {
                AlarmRingingState.Idle
            } else {
                current
            }
        }
    }

    fun resetToIdle() {
        _state.value = AlarmRingingState.Idle
    }
}
