package com.ytmalarm.app.ui.alarms

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

@Immutable
data class FormattedAlarmTime(
    val timeText: String,
    val periodText: String?,
)

@Immutable
sealed interface NextAlarmDelta {
    data object LessThanOneMinute : NextAlarmDelta
    data class Minutes(val minutes: Int) : NextAlarmDelta
    data class HoursMinutes(val hours: Int, val minutes: Int) : NextAlarmDelta
    data class DaysHours(val days: Int, val hours: Int) : NextAlarmDelta
}

@Immutable
sealed interface NextTriggerDay {
    data object Today : NextTriggerDay
    data object Tomorrow : NextTriggerDay
    data class Weekday(val dayOfWeek: DayOfWeek) : NextTriggerDay
}

@Immutable
data class NextTriggerSummary(
    val day: NextTriggerDay,
    val formattedTime: FormattedAlarmTime,
)

object AlarmTimeFormatter {

    fun formatTime(
        hour: Int,
        minute: Int,
        is24Hour: Boolean,
    ): FormattedAlarmTime {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        if (is24Hour) {
            return FormattedAlarmTime(
                timeText = String.format(Locale.US, "%02d:%02d", safeHour, safeMinute),
                periodText = null,
            )
        }
        val displayHour = when {
            safeHour == 0 -> 12
            safeHour > 12 -> safeHour - 12
            else -> safeHour
        }
        val period = if (safeHour < 12) "AM" else "PM"
        return FormattedAlarmTime(
            timeText = String.format(Locale.US, "%d:%02d", displayHour, safeMinute),
            periodText = period,
        )
    }

    fun formatNextAlarmDelta(
        nextTriggerMillis: Long,
        nowMillis: Long,
    ): NextAlarmDelta {
        val diffMillis = (nextTriggerMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = diffMillis / 60_000L
        return when {
            totalMinutes < 1L -> NextAlarmDelta.LessThanOneMinute
            totalMinutes < 60L -> NextAlarmDelta.Minutes(totalMinutes.toInt())
            totalMinutes < 24L * 60L -> {
                val hours = (totalMinutes / 60L).toInt()
                val minutes = (totalMinutes % 60L).toInt()
                NextAlarmDelta.HoursMinutes(hours = hours, minutes = minutes)
            }
            else -> {
                val days = (totalMinutes / (24L * 60L)).toInt()
                val hours = ((totalMinutes % (24L * 60L)) / 60L).toInt()
                NextAlarmDelta.DaysHours(days = days, hours = hours)
            }
        }
    }

    fun formatNextTriggerSummary(
        trigger: ZonedDateTime,
        now: ZonedDateTime,
        is24Hour: Boolean,
    ): NextTriggerSummary {
        val triggerDate = trigger.toLocalDate()
        val nowDate = now.toLocalDate()
        val daysBetween = ChronoUnit.DAYS.between(nowDate, triggerDate)
        val day = when (daysBetween) {
            0L -> NextTriggerDay.Today
            1L -> NextTriggerDay.Tomorrow
            else -> NextTriggerDay.Weekday(trigger.dayOfWeek)
        }
        return NextTriggerSummary(
            day = day,
            formattedTime = formatTime(
                hour = trigger.hour,
                minute = trigger.minute,
                is24Hour = is24Hour,
            ),
        )
    }
}
