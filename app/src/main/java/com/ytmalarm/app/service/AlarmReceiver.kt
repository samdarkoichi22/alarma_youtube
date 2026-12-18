package com.ytmalarm.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Receives exact alarm triggers from [android.app.AlarmManager.setAlarmClock], acquires a
 * 10-second [android.os.PowerManager.PARTIAL_WAKE_LOCK] handoff, and immediately delegates
 * playback to [AlarmPlaybackService] via [ContextCompat.startForegroundService].
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AndroidAlarmScheduler.ACTION_ALARM_TRIGGER) {
            return
        }

        val alarmId = intent.getLongExtra(
            AndroidAlarmScheduler.EXTRA_ALARM_ID,
            AlarmPlaybackService.NO_ALARM_ID,
        )

        AlarmWakeLockHolder.acquireReceiverWakeLock(context)

        val serviceIntent = AlarmPlaybackService.createStartIntent(context, alarmId)
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (error: Exception) {
            Log.e(TAG, "Failed to start AlarmPlaybackService for alarmId=$alarmId", error)
            AlarmWakeLockHolder.releaseReceiverWakeLock()
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
    }
}
