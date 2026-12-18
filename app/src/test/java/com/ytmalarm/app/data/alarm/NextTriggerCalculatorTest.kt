package com.ytmalarm.app.data.alarm

import com.ytmalarm.app.core.database.entity.AlarmEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class NextTriggerCalculatorTest {

    private fun calculatorAt(dateTime: ZonedDateTime): NextTriggerCalculator =
        NextTriggerCalculator(Clock.fixed(dateTime.toInstant(), dateTime.zone))

    @Test
    fun oneShot_oneMinuteAfterNow_triggersToday() {
        val zone = ZoneId.of("America/Mexico_City")
        val now = ZonedDateTime.of(2026, 5, 12, 7, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 1,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 12, 7, 1, 0, 0, zone), result)
    }

    @Test
    fun oneShot_exactSameHourAndMinute_triggersTomorrow() {
        val zone = ZoneId.of("America/Mexico_City")
        val now = ZonedDateTime.of(2026, 5, 12, 7, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 13, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_sameMinuteWithNonZeroSeconds_triggersTomorrow() {
        val zone = ZoneId.of("America/Mexico_City")
        val now = ZonedDateTime.of(2026, 5, 12, 7, 0, 30, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 13, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_oneMinuteBeforeNow_triggersTomorrow() {
        val zone = ZoneId.of("America/Mexico_City")
        val now = ZonedDateTime.of(2026, 5, 12, 7, 1, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 13, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_midnightCrossing_triggersNextDayAtZeroZero() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 5, 12, 23, 59, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 0,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 13, 0, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_endOfMonth_rollsOverToNextMonth() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 1, 31, 23, 30, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 6,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 2, 1, 6, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_leapYearFebruary28_triggersFebruary29() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2028, 2, 28, 23, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2028, 2, 29, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_nonLeapYearFebruary28_triggersMarch1() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 2, 28, 23, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 3, 1, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun oneShot_endOfYear_rollsOverToNextYear() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 31, 23, 59, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 0,
            minute = 5,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2027, 1, 1, 0, 5, 0, 0, zone), result)
    }

    @Test
    fun recurring_singleDayTodayAndFutureTime_triggersToday() {
        val zone = ZoneId.of("UTC")
        // 2026-05-12 is Tuesday
        val now = ZonedDateTime.of(2026, 5, 12, 6, 59, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.TUESDAY,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 12, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun recurring_singleDayTodayAndExactTime_triggersNextWeek() {
        val zone = ZoneId.of("UTC")
        // 2026-05-12 is Tuesday
        val now = ZonedDateTime.of(2026, 5, 12, 7, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.TUESDAY,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 19, 7, 0, 0, 0, zone), result)
    }

    @Test
    fun recurring_multipleDaysMonWedFri_fromTuesday_triggersWednesday() {
        val zone = ZoneId.of("UTC")
        // 2026-05-12 is Tuesday
        val now = ZonedDateTime.of(2026, 5, 12, 10, 0, 0, 0, zone)
        val mask = RepeatDays.fromDays(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 30,
            repeatDaysBitmask = mask,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 13, 7, 30, 0, 0, zone), result)
    }

    @Test
    fun recurring_multipleDaysMonWedFri_fromFridayAfterTime_wrapsToMonday() {
        val zone = ZoneId.of("UTC")
        // 2026-05-15 is Friday
        val now = ZonedDateTime.of(2026, 5, 15, 8, 0, 0, 0, zone)
        val mask = RepeatDays.fromDays(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 30,
            repeatDaysBitmask = mask,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 18, 7, 30, 0, 0, zone), result)
    }

    @Test
    fun recurring_sundayToMondayWrapAround_triggersMonday() {
        val zone = ZoneId.of("UTC")
        // 2026-05-17 is Sunday
        val now = ZonedDateTime.of(2026, 5, 17, 22, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 6,
            minute = 15,
            repeatDaysBitmask = RepeatDays.MONDAY,
        )
        assertEquals(ZonedDateTime.of(2026, 5, 18, 6, 15, 0, 0, zone), result)
    }

    @Test
    fun dstSpringForward_nonExistentGapTime_shiftsForwardToValidOffset() {
        val zone = ZoneId.of("America/New_York")
        // 2026-03-08 02:00 jumps to 03:00 EDT
        val now = ZonedDateTime.of(2026, 3, 8, 1, 30, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 2,
            minute = 30,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, zone), result)
    }

    @Test
    fun dstSpringForward_overnightAlarm_hasEightHoursRealElapsedTime() {
        val zone = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 3, 7, 22, 0, 0, 0, zone)
        val result = calculatorAt(now).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 3, 8, 7, 0, 0, 0, zone), result)
        assertEquals(8L, Duration.between(now.toInstant(), result.toInstant()).toHours())
    }

    @Test
    fun dstFallBack_overlapTimeAndOvernight_handlesRepeatedHourAndTenHourSpan() {
        val zone = ZoneId.of("America/New_York")
        // 2026-11-01 02:00 falls back to 01:00 EST
        val overlapNow = ZonedDateTime.of(2026, 11, 1, 0, 30, 0, 0, zone)
        val overlapResult = calculatorAt(overlapNow).calculateNextTrigger(
            hour = 1,
            minute = 30,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        // Picks earlier offset (EDT, -04:00)
        assertEquals(1L, Duration.between(overlapNow.toInstant(), overlapResult.toInstant()).toHours())

        val overnightNow = ZonedDateTime.of(2026, 10, 31, 22, 0, 0, 0, zone)
        val overnightResult = calculatorAt(overnightNow).calculateNextTrigger(
            hour = 7,
            minute = 0,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        assertEquals(ZonedDateTime.of(2026, 11, 1, 7, 0, 0, 0, zone), overnightResult)
        assertEquals(10L, Duration.between(overnightNow.toInstant(), overnightResult.toInstant()).toHours())
    }

    @Test
    fun alarmEntityOverload_computesExpectedEpochMillis() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 5, 12, 6, 0, 0, 0, zone)
        val alarm = AlarmEntity(
            id = 42L,
            hour = 7,
            minute = 15,
            repeatDaysBitmask = RepeatDays.NONE,
        )
        val expectedMillis = ZonedDateTime.of(2026, 5, 12, 7, 15, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expectedMillis, calculatorAt(now).calculateNextTriggerEpochMillis(alarm))
    }

    @Test
    fun invalidArguments_throwIllegalArgumentException() {
        val calculator = calculatorAt(ZonedDateTime.of(2026, 5, 12, 6, 0, 0, 0, ZoneId.of("UTC")))
        assertThrows(IllegalArgumentException::class.java) {
            calculator.calculateNextTrigger(hour = 24, minute = 0, repeatDaysBitmask = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            calculator.calculateNextTrigger(hour = 7, minute = 60, repeatDaysBitmask = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            calculator.calculateNextTrigger(hour = 7, minute = 0, repeatDaysBitmask = RepeatDays.ALL_DAYS_MASK + 1)
        }
    }
}
