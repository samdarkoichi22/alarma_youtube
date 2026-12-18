package com.ytmalarm.app.service

import androidx.compose.runtime.Immutable
import com.ytmalarm.app.core.database.entity.AlarmEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Reason why the active alarm is playing the local system fallback tone. */
enum class FallbackReason {
    /** Alarm was configured without a YouTube Music playlist (`playlistId == null`). */
    SYSTEM_TONE_CONFIGURED,
    /** No validated internet connection was available. */
    NO_NETWORK,
    /** YouTube Music session was missing or expired (`401`/`403`). */
    SESSION_EXPIRED,
    /** Selected playlist contained no playable tracks. */
    EMPTY_PLAYLIST,
    /** 8-second watchdog expired before ExoPlayer reached `STATE_READY`. */
    WATCHDOG_TIMEOUT,
    /** Stream extraction or ExoPlayer playback failed. */
    PLAYBACK_ERROR,
}

/** Current audio source state for a ringing alarm session. */
@Immutable
sealed interface RingingPlaybackMode {
    /** Resolving playlist tracks / audio stream within the 8-second watchdog window. */
    data object LoadingPlaylist : RingingPlaybackMode

    /** Actively streaming a YouTube Music playlist track inside `AlarmPlaybackService`. */
    data class PlayingPlaylist(
        val trackTitle: String,
        val trackArtist: String,
        val trackArtworkUrl: String?,
        val canSkipNext: Boolean,
        val isSwitchingTrack: Boolean = false,
    ) : RingingPlaybackMode

    /** Looping the device's default alarm tone on `USAGE_ALARM`. */
    data class Fallback(
        val reason: FallbackReason,
    ) : RingingPlaybackMode
}

/**
 * UI state exposed as `StateFlow<RingingUiState>` from [AlarmPlaybackService]
 * (via [AlarmPlaybackStateHolder]) to [com.ytmalarm.app.ui.ringing.AlarmRingingActivity].
 */
@Immutable
sealed interface RingingUiState {
    data object Idle : RingingUiState

    data class Active(
        val sessionId: Long,
        val alarmId: Long,
        val label: String,
        val durationMinutes: Int,
        val remainingMillis: Long,
        val totalDurationMillis: Long,
        val playlistTitle: String? = null,
        val playbackMode: RingingPlaybackMode = RingingPlaybackMode.LoadingPlaylist,
        val isFadingOut: Boolean = false,
    ) : RingingUiState {
        val isFallbackMode: Boolean
            get() = playbackMode is RingingPlaybackMode.Fallback

        val isPlayingPlaylist: Boolean
            get() = playbackMode is RingingPlaybackMode.PlayingPlaylist

        val canSkipNext: Boolean
            get() = (playbackMode as? RingingPlaybackMode.PlayingPlaylist)?.let {
                it.canSkipNext && !it.isSwitchingTrack && !isFadingOut
            } ?: false

        val trackTitle: String?
            get() = (playbackMode as? RingingPlaybackMode.PlayingPlaylist)?.trackTitle

        val trackArtist: String?
            get() = (playbackMode as? RingingPlaybackMode.PlayingPlaylist)?.trackArtist

        val trackArtworkUrl: String?
            get() = (playbackMode as? RingingPlaybackMode.PlayingPlaylist)?.trackArtworkUrl

        val progress: Float
            get() = if (totalDurationMillis <= 0L) {
                0f
            } else {
                (remainingMillis.toFloat() / totalDurationMillis.toFloat()).coerceIn(0f, 1f)
            }
    }
}

/**
 * Single source of truth for the currently ringing alarm UI state (`StateFlow<RingingUiState>`).
 * Owned and mutated exclusively by [AlarmPlaybackService]; observed by UI surfaces.
 */
@Singleton
class AlarmPlaybackStateHolder @Inject constructor() {

    private val sessionIdGenerator = AtomicLong(0L)
    private val _state = MutableStateFlow<RingingUiState>(RingingUiState.Idle)
    val state: StateFlow<RingingUiState> = _state.asStateFlow()

    fun startSession(
        alarmId: Long,
        label: String,
        durationMinutes: Int,
        playbackMode: RingingPlaybackMode = RingingPlaybackMode.LoadingPlaylist,
        playlistTitle: String? = null,
        totalDurationMillisOverride: Long? = null,
    ): Long {
        val safeMinutes = durationMinutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        val totalMs = (totalDurationMillisOverride ?: (safeMinutes * 60_000L)).coerceAtLeast(1_000L)
        val sessionId = sessionIdGenerator.incrementAndGet()
        _state.value = RingingUiState.Active(
            sessionId = sessionId,
            alarmId = alarmId,
            label = label,
            durationMinutes = safeMinutes,
            remainingMillis = totalMs,
            totalDurationMillis = totalMs,
            playlistTitle = playlistTitle,
            playbackMode = playbackMode,
            isFadingOut = false,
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
            if (current is RingingUiState.Active && current.sessionId == sessionId) {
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

    fun updatePlaybackMode(sessionId: Long, playbackMode: RingingPlaybackMode) {
        _state.update { current ->
            if (current is RingingUiState.Active && current.sessionId == sessionId) {
                current.copy(playbackMode = playbackMode)
            } else {
                current
            }
        }
    }

    fun updateRemaining(sessionId: Long, remainingMillis: Long) {
        val safeRemaining = remainingMillis.coerceAtLeast(0L)
        _state.update { current ->
            if (current is RingingUiState.Active && current.sessionId == sessionId) {
                current.copy(remainingMillis = safeRemaining)
            } else {
                current
            }
        }
    }

    fun markFadingOut(sessionId: Long) {
        _state.update { current ->
            if (current is RingingUiState.Active && current.sessionId == sessionId) {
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
            if (current is RingingUiState.Active && current.sessionId == sessionId) {
                RingingUiState.Idle
            } else {
                current
            }
        }
    }

    fun resetToIdle() {
        _state.value = RingingUiState.Idle
    }
}
