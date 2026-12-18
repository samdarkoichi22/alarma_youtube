package com.ytmalarm.app.service

import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.RepeatDays
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Updates Room and [AlarmScheduler] once an alarm stops (either manually or by auto-stop):
 * - One-shot alarms (`repeatDaysBitmask == 0`) are disabled in Room and cancelled.
 * - Recurring enabled alarms are rescheduled for their next occurrence.
 */
@Singleton
class AlarmCompletionHandler @Inject constructor(
    private val alarmRepository: AlarmRepository,
    private val alarmScheduler: AlarmScheduler,
) {

    enum class Outcome {
        NO_RECORD,
        MISSING_IN_DATABASE,
        DISABLED_ONE_SHOT,
        RESCHEDULED_RECURRING,
        ALREADY_DISABLED,
    }

    suspend fun onAlarmFinished(alarmId: Long): Outcome {
        if (alarmId <= 0L) {
            return Outcome.NO_RECORD
        }

        val currentAlarm = alarmRepository.getAlarm(alarmId)
        if (currentAlarm == null) {
            alarmScheduler.cancel(alarmId)
            return Outcome.MISSING_IN_DATABASE
        }

        return when {
            currentAlarm.repeatDaysBitmask == RepeatDays.NONE -> {
                alarmRepository.setAlarmEnabled(currentAlarm.id, enabled = false)
                Outcome.DISABLED_ONE_SHOT
            }
            currentAlarm.isEnabled -> {
                alarmScheduler.schedule(currentAlarm)
                Outcome.RESCHEDULED_RECURRING
            }
            else -> {
                alarmScheduler.cancel(currentAlarm.id)
                Outcome.ALREADY_DISABLED
            }
        }
    }
}
