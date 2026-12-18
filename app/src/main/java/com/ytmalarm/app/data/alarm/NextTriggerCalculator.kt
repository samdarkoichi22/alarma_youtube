package com.ytmalarm.app.data.alarm

import com.ytmalarm.app.core.database.entity.AlarmEntity
import java.time.Clock
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Pure Kotlin calculator for determining the next exact [ZonedDateTime]
 * at which an alarm should fire, supporting one-shot ("only today") and
 * recurring weekday bitmasks across month/year boundaries and DST changes.
 */
class NextTriggerCalculator @Inject constructor(
    private val clock: Clock,
) {
    constructor() : this(Clock.systemDefaultZone())

    fun calculateNextTrigger(
        alarm: AlarmEntity,
        zoneId: ZoneId = clock.zone,
    ): ZonedDateTime = calculateNextTrigger(
        hour = alarm.hour,
        minute = alarm.minute,
        repeatDaysBitmask = alarm.repeatDaysBitmask,
        zoneId = zoneId,
    )

    fun calculateNextTriggerEpochMillis(
        alarm: AlarmEntity,
        zoneId: ZoneId = clock.zone,
    ): Long = calculateNextTrigger(alarm, zoneId).toInstant().toEpochMilli()

    fun calculateNextTriggerEpochMillis(
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        zoneId: ZoneId = clock.zone,
    ): Long = calculateNextTrigger(
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        zoneId = zoneId,
    ).toInstant().toEpochMilli()

    fun calculateNextTrigger(
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        zoneId: ZoneId = clock.zone,
    ): ZonedDateTime {
        require(hour in 0..23) { "Hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "Minute must be in 0..59, was $minute" }
        require(repeatDaysBitmask in 0..RepeatDays.ALL_DAYS_MASK) {
            "repeatDaysBitmask must be in 0..${RepeatDays.ALL_DAYS_MASK}, was $repeatDaysBitmask"
        }

        val now = clock.instant().atZone(zoneId)
        val targetTime = LocalTime.of(hour, minute)

        if (repeatDaysBitmask == RepeatDays.NONE) {
            val todayCandidate = ZonedDateTime.of(now.toLocalDate(), targetTime, zoneId)
            return if (todayCandidate.isAfter(now)) {
                todayCandidate
            } else {
                ZonedDateTime.of(now.toLocalDate().plusDays(1), targetTime, zoneId)
            }
        }

        for (dayOffset in 0L..7L) {
            val candidateDate = now.toLocalDate().plusDays(dayOffset)
            if (RepeatDays.contains(repeatDaysBitmask, candidateDate.dayOfWeek)) {
                val candidate = ZonedDateTime.of(candidateDate, targetTime, zoneId)
                if (candidate.isAfter(now)) {
                    return candidate
                }
            }
        }

        error("Unreachable: valid repeatDaysBitmask=$repeatDaysBitmask produced no trigger within 7 days")
    }
}
