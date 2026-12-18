package com.ytmalarm.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.ytmalarm.app.MainActivity
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.NextTriggerCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface AlarmScheduler {
    fun canScheduleExactAlarms(): Boolean

    /**
     * Schedules [alarm] using [AlarmManager.setAlarmClock] and returns the scheduled
     * trigger epoch millis, or `null` if the alarm is disabled or exact alarm permission
     * is unavailable.
     */
    fun schedule(alarm: AlarmEntity): Long?

    /**
     * Schedules [alarmId] at an exact epoch timestamp using [AlarmManager.setAlarmClock].
     * Returns [triggerAtMillis] on success, or `null` if exact alarm permission is unavailable.
     */
    fun scheduleExactTrigger(alarmId: Long, triggerAtMillis: Long): Long?

    fun cancel(alarmId: Long)
}

@Singleton
class AndroidAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alarmManager: AlarmManager,
    private val nextTriggerCalculator: NextTriggerCalculator,
) : AlarmScheduler {

    override fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

    override fun schedule(alarm: AlarmEntity): Long? {
        if (!alarm.isEnabled) {
            cancel(alarm.id)
            return null
        }
        val triggerAtMillis = nextTriggerCalculator.calculateNextTriggerEpochMillis(alarm)
        return scheduleExactTrigger(alarm.id, triggerAtMillis)
    }

    override fun scheduleExactTrigger(alarmId: Long, triggerAtMillis: Long): Long? {
        if (!canScheduleExactAlarms()) {
            return null
        }

        val showPendingIntent = buildShowPendingIntent(alarmId)
        val triggerPendingIntent = buildTriggerPendingIntent(alarmId)

        val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showPendingIntent)
        alarmManager.setAlarmClock(alarmClockInfo, triggerPendingIntent)
        return triggerAtMillis
    }

    override fun cancel(alarmId: Long) {
        val pendingIntent = buildTriggerPendingIntent(alarmId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildTriggerPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(ACTION_ALARM_TRIGGER)
            .setClassName(context.packageName, ALARM_RECEIVER_CLASS_NAME)
            .putExtra(EXTRA_ALARM_ID, alarmId)

        return PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildShowPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        return PendingIntent.getActivity(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.ytmalarm.app.action.ALARM_TRIGGER"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val ALARM_RECEIVER_CLASS_NAME = "com.ytmalarm.app.service.AlarmReceiver"
    }
}
