package com.ytmalarm.app.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.service.di.IoDispatcher
import com.ytmalarm.app.service.di.MainDispatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Foreground service (`mediaPlayback`) responsible for playing the active alarm,
 * enforcing the `elapsedRealtime` auto-stop timer with a 2-second fade-out, updating
 * Room / [AlarmScheduler] upon completion, and keeping a bounded service `PARTIAL_WAKE_LOCK`.
 */
@AndroidEntryPoint
class AlarmPlaybackService : Service() {

    @Inject
    lateinit var alarmRepository: AlarmRepository

    @Inject
    lateinit var fallbackAudioController: FallbackAudioController

    @Inject
    lateinit var alarmAutoStopRunner: AlarmAutoStopRunner

    @Inject
    lateinit var alarmCompletionHandler: AlarmCompletionHandler

    @Inject
    lateinit var notificationHelper: AlarmNotificationHelper

    @Inject
    lateinit var stateHolder: AlarmPlaybackStateHolder

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    @Inject
    @MainDispatcher
    lateinit var mainDispatcher: CoroutineDispatcher

    private val serviceJob = SupervisorJob()
    private val serviceScope: CoroutineScope by lazy {
        CoroutineScope(serviceJob + mainDispatcher)
    }

    private var activeSessionJob: Job? = null
    private var activeSessionId: Long = NO_SESSION_ID
    private var activeAlarmId: Long = NO_ALARM_ID
    private var isForegroundStarted: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ALARM -> {
                val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, NO_ALARM_ID)
                handleStartAlarm(alarmId)
            }
            ACTION_STOP_ALARM -> {
                handleStopAlarm(startId)
            }
            else -> {
                if (!isForegroundStarted) {
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        fallbackAudioController.stop()
        stateHolder.resetToIdle()
        AlarmWakeLockHolder.releaseAll()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handleStartAlarm(alarmId: Long) {
        if (activeSessionJob?.isActive == true && activeAlarmId == alarmId && alarmId != NO_ALARM_ID) {
            // Ignore duplicate trigger for the already ringing alarm.
            return
        }

        val replacedAlarmId = if (activeSessionJob?.isActive == true) activeAlarmId else NO_ALARM_ID
        activeSessionJob?.cancel()
        activeSessionJob = null

        val sessionId = stateHolder.startSession(
            alarmId = alarmId,
            label = "",
            durationMinutes = AlarmEntity.DEFAULT_DURATION_MINUTES,
            isFallbackMode = true,
        )
        activeSessionId = sessionId
        activeAlarmId = alarmId

        val initialNotification = notificationHelper.buildAlarmNotification(
            alarmId = alarmId,
            label = "",
            durationMinutes = AlarmEntity.DEFAULT_DURATION_MINUTES,
            isFadingOut = false,
        )
        enterForeground(initialNotification)

        AlarmWakeLockHolder.acquireServiceWakeLock(this, AlarmEntity.DEFAULT_DURATION_MINUTES)
        AlarmWakeLockHolder.releaseReceiverWakeLock()

        if (replacedAlarmId != NO_ALARM_ID && replacedAlarmId != alarmId) {
            serviceScope.launch {
                finalizeAlarmRecordSafely(replacedAlarmId)
            }
        }

        activeSessionJob = serviceScope.launch {
            runAlarmSession(sessionId = sessionId, alarmId = alarmId)
        }
    }

    private suspend fun runAlarmSession(sessionId: Long, alarmId: Long) {
        val alarm = loadAlarmSafely(alarmId)
        val label = alarm?.label.orEmpty()
        val durationMinutes = (alarm?.durationMinutes ?: AlarmEntity.DEFAULT_DURATION_MINUTES)
            .coerceIn(AlarmEntity.MIN_DURATION_MINUTES, AlarmEntity.MAX_DURATION_MINUTES)

        AlarmWakeLockHolder.acquireServiceWakeLock(this@AlarmPlaybackService, durationMinutes)
        stateHolder.updateAlarmMetadata(
            sessionId = sessionId,
            label = label,
            durationMinutes = durationMinutes,
        )
        notificationHelper.updateNotification(
            notificationHelper.buildAlarmNotification(
                alarmId = alarmId,
                label = label,
                durationMinutes = durationMinutes,
                isFadingOut = false,
            ),
        )

        try {
            withContext(ioDispatcher) {
                fallbackAudioController.start()
            }
        } catch (error: CancellationException) {
            if (activeSessionId == NO_SESSION_ID) {
                fallbackAudioController.stop()
            }
            throw error
        }

        if (activeSessionId != sessionId) {
            if (activeSessionId == NO_SESSION_ID) {
                fallbackAudioController.stop()
            }
            return
        }

        alarmAutoStopRunner.runCountdownAndFadeOut(
            durationMinutes = durationMinutes,
            onRemainingChanged = { remainingMs ->
                stateHolder.updateRemaining(sessionId, remainingMs)
            },
            onFadeOutStarted = {
                stateHolder.markFadingOut(sessionId)
                notificationHelper.updateNotification(
                    notificationHelper.buildAlarmNotification(
                        alarmId = alarmId,
                        label = label,
                        durationMinutes = durationMinutes,
                        isFadingOut = true,
                    ),
                )
            },
            onVolumeChanged = { volume ->
                fallbackAudioController.setVolume(volume)
            },
        )

        // Auto-stop completed naturally after fade-out.
        completeAndShutdown(sessionId = sessionId, alarmId = alarmId)
    }

    private fun handleStopAlarm(startId: Int) {
        val sessionId = activeSessionId
        val alarmId = activeAlarmId
        if (sessionId == NO_SESSION_ID) {
            fallbackAudioController.stop()
            stateHolder.resetToIdle()
            AlarmWakeLockHolder.releaseAll()
            if (isForegroundStarted) {
                exitForeground()
            }
            stopSelf(startId)
            return
        }

        activeSessionJob?.cancel()
        activeSessionJob = null
        activeSessionId = NO_SESSION_ID
        activeAlarmId = NO_ALARM_ID

        // Stop audio and close the lock-screen UI immediately for responsive UX.
        fallbackAudioController.stop()
        stateHolder.clearSession(sessionId)

        serviceScope.launch {
            withContext(NonCancellable) {
                finalizeAlarmRecordSafely(alarmId)
            }
            if (activeSessionId == NO_SESSION_ID) {
                AlarmWakeLockHolder.releaseAll()
                exitForeground()
                stopSelf()
            }
        }
    }

    private suspend fun completeAndShutdown(sessionId: Long, alarmId: Long) {
        if (activeSessionId != sessionId) {
            return
        }
        activeSessionId = NO_SESSION_ID
        activeAlarmId = NO_ALARM_ID
        activeSessionJob = null

        fallbackAudioController.stop()
        stateHolder.clearSession(sessionId)

        withContext(NonCancellable) {
            finalizeAlarmRecordSafely(alarmId)
        }

        if (activeSessionId == NO_SESSION_ID) {
            AlarmWakeLockHolder.releaseAll()
            exitForeground()
            stopSelf()
        }
    }

    private suspend fun loadAlarmSafely(alarmId: Long): AlarmEntity? {
        if (alarmId == NO_ALARM_ID) return null
        return try {
            withContext(ioDispatcher) {
                alarmRepository.getAlarm(alarmId)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Failed to load alarmId=$alarmId; continuing with safe defaults", error)
            null
        }
    }

    private suspend fun finalizeAlarmRecordSafely(alarmId: Long) {
        try {
            withContext(ioDispatcher) {
                alarmCompletionHandler.onAlarmFinished(alarmId)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Failed to finalize Room/AlarmManager state for alarmId=$alarmId", error)
        }
    }

    private fun enterForeground(notification: Notification) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            AlarmNotificationHelper.NOTIFICATION_ID,
            notification,
            serviceType,
        )
        isForegroundStarted = true
    }

    private fun exitForeground() {
        if (!isForegroundStarted) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isForegroundStarted = false
    }

    companion object {
        private const val TAG = "AlarmPlaybackService"
        private const val NO_SESSION_ID = -1L
        const val NO_ALARM_ID = -1L

        const val ACTION_START_ALARM = "com.ytmalarm.app.service.action.START_ALARM"
        const val ACTION_STOP_ALARM = "com.ytmalarm.app.service.action.STOP_ALARM"
        const val EXTRA_ALARM_ID = AndroidAlarmScheduler.EXTRA_ALARM_ID

        fun createStartIntent(context: Context, alarmId: Long): Intent =
            Intent(context, AlarmPlaybackService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(EXTRA_ALARM_ID, alarmId)
            }

        fun createStopIntent(context: Context): Intent =
            Intent(context, AlarmPlaybackService::class.java).apply {
                action = ACTION_STOP_ALARM
            }
    }
}
