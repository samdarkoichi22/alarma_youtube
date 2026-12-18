package com.ytmalarm.app.data.alarm

import com.ytmalarm.app.core.database.dao.AlarmDao
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.service.AlarmScheduler
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

interface AlarmRepository {
    fun observeAlarms(): Flow<List<AlarmEntity>>
    fun observeAlarm(alarmId: Long): Flow<AlarmEntity?>
    suspend fun getAlarm(alarmId: Long): AlarmEntity?
    suspend fun getEnabledAlarms(): List<AlarmEntity>
    suspend fun saveAlarm(alarm: AlarmEntity): Long
    suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean)
    suspend fun deleteAlarm(alarmId: Long)
    suspend fun rescheduleAllEnabledAlarms(): Int
}

@Singleton
class DefaultAlarmRepository @Inject constructor(
    private val alarmDao: AlarmDao,
    private val alarmScheduler: AlarmScheduler,
    private val clock: Clock,
) : AlarmRepository {

    override fun observeAlarms(): Flow<List<AlarmEntity>> = alarmDao.observeAll()

    override fun observeAlarm(alarmId: Long): Flow<AlarmEntity?> = alarmDao.observeById(alarmId)

    override suspend fun getAlarm(alarmId: Long): AlarmEntity? = alarmDao.getById(alarmId)

    override suspend fun getEnabledAlarms(): List<AlarmEntity> = alarmDao.getEnabled()

    override suspend fun saveAlarm(alarm: AlarmEntity): Long {
        require(alarm.hour in 0..23) { "Hour must be in 0..23, was ${alarm.hour}" }
        require(alarm.minute in 0..59) { "Minute must be in 0..59, was ${alarm.minute}" }
        require(alarm.durationMinutes in AlarmEntity.MIN_DURATION_MINUTES..AlarmEntity.MAX_DURATION_MINUTES) {
            "durationMinutes must be in ${AlarmEntity.MIN_DURATION_MINUTES}..${AlarmEntity.MAX_DURATION_MINUTES}, was ${alarm.durationMinutes}"
        }
        require(alarm.repeatDaysBitmask in 0..RepeatDays.ALL_DAYS_MASK) {
            "repeatDaysBitmask must be in 0..${RepeatDays.ALL_DAYS_MASK}, was ${alarm.repeatDaysBitmask}"
        }

        val normalizedAlarm = if (alarm.createdAtEpochMs == 0L) {
            alarm.copy(createdAtEpochMs = clock.millis())
        } else {
            alarm
        }

        val persistedAlarm = if (normalizedAlarm.id == 0L) {
            val insertedId = alarmDao.insert(normalizedAlarm)
            normalizedAlarm.copy(id = insertedId)
        } else {
            alarmDao.update(normalizedAlarm)
            normalizedAlarm
        }

        if (persistedAlarm.isEnabled) {
            alarmScheduler.schedule(persistedAlarm)
        } else {
            alarmScheduler.cancel(persistedAlarm.id)
        }

        return persistedAlarm.id
    }

    override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
        alarmDao.setEnabled(alarmId, enabled)
        if (enabled) {
            val alarm = alarmDao.getById(alarmId)
            if (alarm != null) {
                alarmScheduler.schedule(alarm)
            }
        } else {
            alarmScheduler.cancel(alarmId)
        }
    }

    override suspend fun deleteAlarm(alarmId: Long) {
        alarmScheduler.cancel(alarmId)
        alarmDao.deleteById(alarmId)
    }

    override suspend fun rescheduleAllEnabledAlarms(): Int {
        val enabledAlarms = alarmDao.getEnabled()
        var scheduledCount = 0
        for (alarm in enabledAlarms) {
            if (alarmScheduler.schedule(alarm) != null) {
                scheduledCount++
            }
        }
        return scheduledCount
    }
}
