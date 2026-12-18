package com.ytmalarm.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ytmalarm.app.R
import com.ytmalarm.app.ui.ringing.AlarmRingingActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds and updates the high-priority [NotificationCompat.CATEGORY_ALARM] foreground
 * notification with a silent channel (audio is owned by [AlarmPlaybackService]), a
 * [FullScreenIntent] targeting [AlarmRingingActivity], and a quick "Detener" action.
 */
@Singleton
class AlarmNotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationManager: NotificationManager,
) {

    fun ensureChannelCreated() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.alarm_notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alarm_notification_channel_description)
            // Audio is controlled exclusively by AlarmPlaybackService via USAGE_ALARM.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun buildAlarmNotification(
        alarmId: Long,
        label: String,
        durationMinutes: Int,
        isFadingOut: Boolean,
        contentTextOverride: String? = null,
    ): Notification {
        ensureChannelCreated()

        val fullScreenPendingIntent = buildFullScreenPendingIntent(alarmId)
        val stopPendingIntent = buildStopPendingIntent()

        val title = label.ifBlank {
            context.getString(R.string.alarm_notification_default_title)
        }
        val contentText = when {
            isFadingOut -> context.getString(R.string.alarm_notification_fading_text)
            !contentTextOverride.isNullOrBlank() -> contentTextOverride
            else -> context.getString(R.string.alarm_notification_default_text, durationMinutes)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(
                R.drawable.ic_alarm_notification,
                context.getString(R.string.alarm_notification_action_stop),
                stopPendingIntent,
            )
            .build()
    }

    fun updateNotification(notification: Notification) {
        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Best-effort notification update.
        }
    }

    fun canUseFullScreenIntent(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notificationManager.canUseFullScreenIntent()
        } else {
            true
        }

    private fun buildFullScreenPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(AndroidAlarmScheduler.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getActivity(
            context,
            FULL_SCREEN_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStopPendingIntent(): PendingIntent {
        val stopIntent = AlarmPlaybackService.createStopIntent(context)
        return PendingIntent.getService(
            context,
            STOP_ACTION_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "ytmalarm_alarm_playback"
        const val NOTIFICATION_ID = 1001
        private const val FULL_SCREEN_REQUEST_CODE = 2001
        private const val STOP_ACTION_REQUEST_CODE = 2002
    }
}
