package com.ytmalarm.app.ui.ringing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class RingingTimeFormatterTest {

    @Test
    fun formatRemainingCountdown_formatsMinutesSecondsAndHours() {
        assertEquals("00:00", RingingTimeFormatter.formatRemainingCountdown(0L))
        assertEquals("00:00", RingingTimeFormatter.formatRemainingCountdown(-500L))
        assertEquals("00:01", RingingTimeFormatter.formatRemainingCountdown(1L))
        assertEquals("00:01", RingingTimeFormatter.formatRemainingCountdown(1_000L))
        assertEquals("01:00", RingingTimeFormatter.formatRemainingCountdown(59_001L))
        assertEquals("01:00", RingingTimeFormatter.formatRemainingCountdown(60_000L))
        assertEquals("04:12", RingingTimeFormatter.formatRemainingCountdown(252_000L))
        assertEquals("1:00:00", RingingTimeFormatter.formatRemainingCountdown(3_600_000L))
        assertEquals("2:00:00", RingingTimeFormatter.formatRemainingCountdown(7_200_000L))
    }

    @Test
    fun formatCurrentClock_formats24HourTimeWithoutPeriod() {
        val midnight = RingingTimeFormatter.formatCurrentClock(LocalTime.of(0, 5), is24Hour = true)
        assertEquals("00:05", midnight.timeText)
        assertNull(midnight.periodText)

        val evening = RingingTimeFormatter.formatCurrentClock(LocalTime.of(22, 45), is24Hour = true)
        assertEquals("22:45", evening.timeText)
        assertNull(evening.periodText)
    }

    @Test
    fun formatCurrentClock_formats12HourTimeWithAmPm() {
        val midnight = RingingTimeFormatter.formatCurrentClock(LocalTime.of(0, 5), is24Hour = false)
        assertEquals("12:05", midnight.timeText)
        assertEquals("AM", midnight.periodText)

        val morning = RingingTimeFormatter.formatCurrentClock(LocalTime.of(6, 30), is24Hour = false)
        assertEquals("6:30", morning.timeText)
        assertEquals("AM", morning.periodText)

        val noon = RingingTimeFormatter.formatCurrentClock(LocalTime.of(12, 0), is24Hour = false)
        assertEquals("12:00", noon.timeText)
        assertEquals("PM", noon.periodText)

        val afternoon = RingingTimeFormatter.formatCurrentClock(LocalTime.of(13, 45), is24Hour = false)
        assertEquals("1:45", afternoon.timeText)
        assertEquals("PM", afternoon.periodText)
    }
}
