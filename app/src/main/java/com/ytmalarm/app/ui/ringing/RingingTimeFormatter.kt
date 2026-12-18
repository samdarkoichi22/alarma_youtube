package com.ytmalarm.app.ui.ringing

import java.time.LocalTime
import java.util.Locale

data class FormattedClock(
    val timeText: String,
    val periodText: String?,
)

object RingingTimeFormatter {

    /**
     * Formats [remainingMillis] as `MM:SS` for durations under one hour, or `H:MM:SS`
     * for durations of 60 minutes or more, rounding sub-second remainders upward so
     * `00:00` is only displayed once the countdown actually reaches zero.
     */
    fun formatRemainingCountdown(remainingMillis: Long): String {
        val clampedMs = remainingMillis.coerceAtLeast(0L)
        val totalSeconds = (clampedMs + 999L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L

        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatCurrentClock(time: LocalTime, is24Hour: Boolean): FormattedClock {
        if (is24Hour) {
            return FormattedClock(
                timeText = String.format(Locale.US, "%02d:%02d", time.hour, time.minute),
                periodText = null,
            )
        }

        val hour12 = when (val mod = time.hour % 12) {
            0 -> 12
            else -> mod
        }
        val period = if (time.hour < 12) "AM" else "PM"
        return FormattedClock(
            timeText = String.format(Locale.US, "%d:%02d", hour12, time.minute),
            periodText = period,
        )
    }
}
