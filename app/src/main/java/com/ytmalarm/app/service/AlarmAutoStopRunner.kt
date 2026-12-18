package com.ytmalarm.app.service

import com.ytmalarm.app.core.database.entity.AlarmEntity
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the elapsed-realtime countdown for `durationMinutes` followed by a smooth
 * 2-second volume fade-out.
 *
 * Exposes a suspending API so the calling lifecycle owner ([AlarmPlaybackService]) owns
 * cancellation when the user stops the alarm manually.
 */
@Singleton
class AlarmAutoStopRunner @Inject constructor(
    private val elapsedClock: ElapsedRealtimeClock,
) {

    suspend fun runCountdownAndFadeOut(
        durationMinutes: Int,
        onRemainingChanged: (remainingMillis: Long) -> Unit,
        onFadeOutStarted: () -> Unit,
        onVolumeChanged: (volume: Float) -> Unit,
    ) {
        val safeMinutes = durationMinutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        val totalDurationMs = safeMinutes * 60_000L
        val endElapsedMs = elapsedClock.elapsedRealtimeMillis() + totalDurationMs

        while (true) {
            val remainingMs = (endElapsedMs - elapsedClock.elapsedRealtimeMillis()).coerceAtLeast(0L)
            onRemainingChanged(remainingMs)
            if (remainingMs == 0L) {
                break
            }
            delay(minOf(COUNTDOWN_TICK_MS, remainingMs))
        }

        onFadeOutStarted()

        val fadeEndElapsedMs = elapsedClock.elapsedRealtimeMillis() + FADE_OUT_DURATION_MS
        while (true) {
            val fadeRemainingMs = (fadeEndElapsedMs - elapsedClock.elapsedRealtimeMillis()).coerceAtLeast(0L)
            val volume = (fadeRemainingMs.toFloat() / FADE_OUT_DURATION_MS.toFloat()).coerceIn(0f, 1f)
            onVolumeChanged(volume)
            if (fadeRemainingMs == 0L) {
                break
            }
            delay(minOf(FADE_OUT_STEP_MS, fadeRemainingMs))
        }
    }

    companion object {
        const val FADE_OUT_DURATION_MS = 2_000L
        const val COUNTDOWN_TICK_MS = 250L
        const val FADE_OUT_STEP_MS = 50L
    }
}
