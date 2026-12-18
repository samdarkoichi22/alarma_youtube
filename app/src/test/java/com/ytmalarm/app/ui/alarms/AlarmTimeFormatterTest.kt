package com.ytmalarm.app.ui.alarms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneOffset
import java.time.ZonedDateTime

class AlarmTimeFormatterTest {

    @Test
    fun formatTime_24Hour_padsWithZero() {
        val formatted = AlarmTimeFormatter.formatTime(hour = 6, minute = 5, is24Hour = true)
        assertEquals("06:05", formatted.timeText)
        assertNull(formatted.periodText)
    }

    @Test
    fun formatTime_12Hour_handlesMidnightAndNoon() {
        val midnight = AlarmTimeFormatter.formatTime(hour = 0, minute = 30, is24Hour = false)
        assertEquals("12:30", midnight.timeText)
        assertEquals("AM", midnight.periodText)

        val noon = AlarmTimeFormatter.formatTime(hour = 12, minute = 0, is24Hour = false)
        assertEquals("12:00", noon.timeText)
        assertEquals("PM", noon.periodText)

        val evening = AlarmTimeFormatter.formatTime(hour = 22, minute = 15, is24Hour = false)
        assertEquals("10:15", evening.timeText)
        assertEquals("PM", evening.periodText)
    }

    @Test
    fun formatNextAlarmDelta_selectsExpectedBuckets() {
        assertEquals(
            NextAlarmDelta.LessThanOneMinute,
            AlarmTimeFormatter.formatNextAlarmDelta(nextTriggerMillis = 45_000L, nowMillis = 0L),
        )
        assertEquals(
            NextAlarmDelta.Minutes(12),
            AlarmTimeFormatter.formatNextAlarmDelta(nextTriggerMillis = 12 * 60_000L, nowMillis = 0L),
        )
        assertEquals(
            NextAlarmDelta.HoursMinutes(hours = 6, minutes = 42),
            AlarmTimeFormatter.formatNextAlarmDelta(
                nextTriggerMillis = (6 * 60L + 42L) * 60_000L,
                nowMillis = 0L,
            ),
        )
        assertEquals(
            NextAlarmDelta.DaysHours(days = 2, hours = 3),
            AlarmTimeFormatter.formatNextAlarmDelta(
                nextTriggerMillis = (2 * 24L + 3L) * 3_600_000L,
                nowMillis = 0L,
            ),
        )
    }

    @Test
    fun formatNextTriggerSummary_distinguishesTodayTomorrowAndWeekday() {
        val now = ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, ZoneOffset.UTC) // Friday

        val today = AlarmTimeFormatter.formatNextTriggerSummary(
            trigger = now.withHour(22).withMinute(30),
            now = now,
            is24Hour = false,
        )
        assertEquals(NextTriggerDay.Today, today.day)
        assertEquals("10:30", today.formattedTime.timeText)
        assertEquals("PM", today.formattedTime.periodText)

        val tomorrow = AlarmTimeFormatter.formatNextTriggerSummary(
            trigger = now.plusDays(1).withHour(6).withMinute(30),
            now = now,
            is24Hour = false,
        )
        assertEquals(NextTriggerDay.Tomorrow, tomorrow.day)
        assertEquals("6:30", tomorrow.formattedTime.timeText)
        assertEquals("AM", tomorrow.formattedTime.periodText)

        val monday = AlarmTimeFormatter.formatNextTriggerSummary(
            trigger = now.plusDays(3).withHour(7).withMinute(15),
            now = now,
            is24Hour = true,
        )
        assertEquals(NextTriggerDay.Weekday(DayOfWeek.MONDAY), monday.day)
        assertEquals("07:15", monday.formattedTime.timeText)
    }
}
