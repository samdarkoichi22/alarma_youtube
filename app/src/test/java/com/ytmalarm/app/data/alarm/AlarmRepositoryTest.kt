package com.ytmalarm.app.data.alarm

import com.ytmalarm.app.core.database.dao.AlarmDao
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.service.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class AlarmRepositoryTest {

    private val fixedClock = Clock.fixed(Instant.parse("2026-05-12T06:00:00Z"), ZoneOffset.UTC)

    @Test
    fun saveNewEnabledAlarm_insertsSetsTimestampAndSchedules() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val id = repository.saveAlarm(
            AlarmEntity(hour = 7, minute = 30, label = "Wake up", isEnabled = true),
        )

        val stored = dao.getById(id)!!
        assertEquals(fixedClock.millis(), stored.createdAtEpochMs)
        assertEquals(listOf(id), scheduler.scheduledIds)
        assertTrue(scheduler.cancelledIds.isEmpty())
    }

    @Test
    fun saveNewDisabledAlarm_insertsAndCancelsInsteadOfScheduling() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val id = repository.saveAlarm(
            AlarmEntity(hour = 8, minute = 0, isEnabled = false),
        )

        assertTrue(scheduler.scheduledIds.isEmpty())
        assertEquals(listOf(id), scheduler.cancelledIds)
    }

    @Test
    fun editExistingAlarm_updatesDaoAndReschedules() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val id = repository.saveAlarm(AlarmEntity(hour = 7, minute = 0, isEnabled = true))
        scheduler.scheduledIds.clear()

        val updated = dao.getById(id)!!.copy(hour = 9, minute = 15)
        repository.saveAlarm(updated)

        assertEquals(9, dao.getById(id)?.hour)
        assertEquals(15, dao.getById(id)?.minute)
        assertEquals(listOf(id), scheduler.scheduledIds)
    }

    @Test
    fun setAlarmEnabled_togglesScheduleAndCancel() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val id = repository.saveAlarm(AlarmEntity(hour = 7, minute = 0, isEnabled = true))
        scheduler.scheduledIds.clear()

        repository.setAlarmEnabled(id, enabled = false)
        assertFalse(dao.getById(id)!!.isEnabled)
        assertEquals(listOf(id), scheduler.cancelledIds)

        repository.setAlarmEnabled(id, enabled = true)
        assertTrue(dao.getById(id)!!.isEnabled)
        assertEquals(listOf(id), scheduler.scheduledIds)
    }

    @Test
    fun deleteAlarm_cancelsAndDeletesFromDao() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val id = repository.saveAlarm(AlarmEntity(hour = 7, minute = 0, isEnabled = true))
        repository.deleteAlarm(id)

        assertNull(dao.getById(id))
        assertTrue(scheduler.cancelledIds.contains(id))
    }

    @Test
    fun rescheduleAllEnabledAlarms_onlySchedulesEnabledAlarms() = runTest {
        val dao = FakeAlarmDao()
        val scheduler = FakeAlarmScheduler()
        val repository = DefaultAlarmRepository(dao, scheduler, fixedClock)

        val enabledId1 = repository.saveAlarm(AlarmEntity(hour = 6, minute = 30, isEnabled = true))
        repository.saveAlarm(AlarmEntity(hour = 7, minute = 0, isEnabled = false))
        val enabledId2 = repository.saveAlarm(AlarmEntity(hour = 8, minute = 45, isEnabled = true))
        scheduler.scheduledIds.clear()

        val count = repository.rescheduleAllEnabledAlarms()

        assertEquals(2, count)
        assertEquals(listOf(enabledId1, enabledId2), scheduler.scheduledIds)
    }

    private class FakeAlarmDao : AlarmDao {
        private var nextId = 1L
        private val state = MutableStateFlow<List<AlarmEntity>>(emptyList())

        override fun observeAll(): Flow<List<AlarmEntity>> =
            state.map { list -> list.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id })) }

        override fun observeById(alarmId: Long): Flow<AlarmEntity?> =
            state.map { list -> list.find { it.id == alarmId } }

        override suspend fun getAll(): List<AlarmEntity> =
            state.value.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))

        override suspend fun getEnabled(): List<AlarmEntity> =
            getAll().filter { it.isEnabled }

        override suspend fun getById(alarmId: Long): AlarmEntity? =
            state.value.find { it.id == alarmId }

        override suspend fun insert(alarm: AlarmEntity): Long {
            val assignedId = if (alarm.id == 0L) nextId++ else alarm.id
            val entity = alarm.copy(id = assignedId)
            state.value = state.value.filterNot { it.id == assignedId } + entity
            return assignedId
        }

        override suspend fun update(alarm: AlarmEntity) {
            state.value = state.value.map { if (it.id == alarm.id) alarm else it }
        }

        override suspend fun setEnabled(alarmId: Long, isEnabled: Boolean) {
            state.value = state.value.map {
                if (it.id == alarmId) it.copy(isEnabled = isEnabled) else it
            }
        }

        override suspend fun deleteById(alarmId: Long) {
            state.value = state.value.filterNot { it.id == alarmId }
        }
    }

    private class FakeAlarmScheduler : AlarmScheduler {
        val scheduledIds = mutableListOf<Long>()
        val cancelledIds = mutableListOf<Long>()
        var exactAlarmsAllowed = true

        override fun canScheduleExactAlarms(): Boolean = exactAlarmsAllowed

        override fun schedule(alarm: AlarmEntity): Long? {
            if (!alarm.isEnabled || !exactAlarmsAllowed) return null
            scheduledIds.add(alarm.id)
            return alarm.createdAtEpochMs + 60_000L
        }

        override fun scheduleExactTrigger(alarmId: Long, triggerAtMillis: Long): Long? {
            if (!exactAlarmsAllowed) return null
            scheduledIds.add(alarmId)
            return triggerAtMillis
        }

        override fun cancel(alarmId: Long) {
            cancelledIds.add(alarmId)
        }
    }
}
