package com.ytmalarm.app.data.alarm

import java.time.DayOfWeek

object RepeatDays {
    const val NONE = 0
    const val MONDAY = 1 shl 0
    const val TUESDAY = 1 shl 1
    const val WEDNESDAY = 1 shl 2
    const val THURSDAY = 1 shl 3
    const val FRIDAY = 1 shl 4
    const val SATURDAY = 1 shl 5
    const val SUNDAY = 1 shl 6
    const val ALL_DAYS_MASK = 0b111_1111

    fun bitFor(dayOfWeek: DayOfWeek): Int = 1 shl (dayOfWeek.value - 1)

    fun contains(bitmask: Int, dayOfWeek: DayOfWeek): Boolean =
        (bitmask and bitFor(dayOfWeek)) != 0

    fun fromDays(vararg days: DayOfWeek): Int =
        days.fold(NONE) { acc, day -> acc or bitFor(day) }

    fun toDays(bitmask: Int): Set<DayOfWeek> =
        DayOfWeek.entries.filterTo(linkedSetOf()) { contains(bitmask, it) }
}
