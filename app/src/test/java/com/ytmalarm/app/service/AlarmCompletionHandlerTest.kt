package com.ytmalarm.app.service

import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.RepeatDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class AlarmCompletionHandlerTest {

    @Test
    fun oneShotAlarm_disablesInRepositoryAndCancelsScheduler() = runTest {
        val repository = FakeAlarmRepository()
        val scheduler = RecordingAlarmScheduler()
        val handler = AlarmCompletionHandler(repository, scheduler)

        val id = repository.saveAlarm(
            AlarmEntity(
                hour = 7,
                minute = 0,
                isEnabled = true,
                repeatDaysBitmask = RepeatDays.NONE,
            ),
        )

        val outcome = handler.onAlarmFinished(id)

        assertEquals(AlarmCompletionHandler.Outcome.DISABLED_ONE_SHOT, outcome)
        assertFalse(repository.getAlarm(id)!!.isEnabled)
        assertEquals(listOf(id), repository.disabledIds)
        assertTrue(scheduler.scheduledAlarms.isEmpty())
    }

    @Test
    fun recurringEnabledAlarm_staysEnabledAndReschedulesNextOccurrence() = runTest {
        val repository = FakeAlarmRepository()
        val scheduler = RecordingAlarmScheduler()
        val handler = AlarmCompletionHandler(repository, scheduler)

        val mask = RepeatDays.fromDays(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        val id = repository.saveAlarm(
            AlarmEntity(
                hour = 6,
                minute = 30,
                isEnabled = true,
                repeatDaysBitmask = mask,
            ),
        )

        val outcome = handler.onAlarmFinished(id)

        assertEquals(AlarmCompletionHandler.Outcome.RESCHEDULED_RECURRING, outcome)
        assertTrue(repository.getAlarm(id)!!.isEnabled)
        assertEquals(listOf(id), scheduler.scheduledAlarms.map { it.id })
        assertTrue(scheduler.cancelledIds.isEmpty())
    }

    @Test
    fun recurringAlreadyDisabledAlarm_cancelsWithoutRescheduling() = runTest {
        val repository = FakeAlarmRepository()
        val scheduler = RecordingAlarmScheduler()
        val handler = AlarmCompletionHandler(repository, scheduler)

        val mask = RepeatDays.fromDays(DayOfWeek.FRIDAY)
        val id = repository.saveAlarm(
            AlarmEntity(
                hour = 8,
                minute = 0,
                isEnabled = false,
                repeatDaysBitmask = mask,
            ),
        )

        val outcome = handler.onAlarmFinished(id)

        assertEquals(AlarmCompletionHandler.Outcome.ALREADY_DISABLED, outcome)
        assertTrue(scheduler.scheduledAlarms.isEmpty())
        assertEquals(listOf(id), scheduler.cancelledIds)
    }

    @Test
    fun missingAlarmInDatabase_cancelsScheduler() = runTest {
        val repository = FakeAlarmRepository()
        val scheduler = RecordingAlarmScheduler()
        val handler = AlarmCompletionHandler(repository, scheduler)

        val outcome = handler.onAlarmFinished(42L)

        assertEquals(AlarmCompletionHandler.Outcome.MISSING_IN_DATABASE, outcome)
        assertEquals(listOf(42L), scheduler.cancelledIds)
    }

    @Test
    fun nonPositiveAlarmId_returnsNoRecordWithoutSideEffects() = runTest {
        val repository = FakeAlarmRepository()
        val scheduler = RecordingAlarmScheduler()
        val handler = AlarmCompletionHandler(repository, scheduler)

        val outcome = handler.onAlarmFinished(AlarmPlaybackService.NO_ALARM_ID)

        assertEquals(AlarmCompletionHandler.Outcome.NO_RECORD, outcome)
        assertTrue(scheduler.scheduledAlarms.isEmpty())
        assertTrue(scheduler.cancelledIds.isEmpty())
        assertTrue(repository.disabledIds.isEmpty())
    }

    private class FakeAlarmRepository : AlarmRepository {
        private var nextId = 1L
        private val alarms = MutableStateFlow<List<AlarmEntity>>(emptyList())
        val disabledIds = mutableListOf<Long>()

        override fun observeAlarms(): Flow<List<AlarmEntity>> = alarms

        override fun observeAlarm(alarmId: Long): Flow<AlarmEntity?> =
            alarms.map { list -> list.find { it.id == alarmId } }

        override suspend fun getAlarm(alarmId: Long): AlarmEntity? =
            alarms.value.find { it.id == alarmId }

        override suspend fun getEnabledAlarms(): List<AlarmEntity> =
            alarms.value.filter { it.isEnabled }

        override suspend fun saveAlarm(alarm: AlarmEntity): Long {
            val id = if (alarm.id == 0L) nextId++ else alarm.id
            val entity = alarm.copy(id = id)
            alarms.value = alarms.value.filterNot { it.id == id } + entity
            return id
        }

        override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
            if (!enabled) {
                disabledIds.add(alarmId)
            }
            alarms.value = alarms.value.map {
                if (it.id == alarmId) it.copy(isEnabled = enabled) else it
            }
        }

        override suspend fun deleteAlarm(alarmId: Long) {
            alarms.value = alarms.value.filterNot { it.id == alarmId }
        }

        override suspend fun rescheduleAllEnabledAlarms(): Int = getEnabledAlarms().size
    }

    private class RecordingAlarmScheduler : AlarmScheduler {
        val scheduledAlarms = mutableListOf<AlarmEntity>()
        val cancelledIds = mutableListOf<Long>()

        override fun canScheduleExactAlarms(): Boolean = true

        override fun schedule(alarm: AlarmEntity): Long? {
            scheduledAlarms.add(alarm)
            return 1_000L
        }

        override fun scheduleExactTrigger(alarmId: Long, triggerAtMillis: Long): Long? =
            triggerAtMillis

        override fun cancel(alarmId: Long) {
            cancelledIds.add(alarmId)
        }
    }
}
