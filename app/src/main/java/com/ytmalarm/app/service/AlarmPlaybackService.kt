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
import com.ytmalarm.app.R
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Foreground service (`mediaPlayback`) responsible for playing the active alarm (in-app
 * Media3 ExoPlayer playlist streaming with an 8-second fallback Watchdog), enforcing the
 * `elapsedRealtime` auto-stop timer with a 2-second fade-out, updating Room / [AlarmScheduler]
 * upon completion, and holding a bounded service `PARTIAL_WAKE_LOCK`.
 */
@AndroidEntryPoint
class AlarmPlaybackService : Service() {

    @Inject
    lateinit var alarmRepository: AlarmRepository

    @Inject
    lateinit var alarmAudioOrchestrator: AlarmAudioOrchestrator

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

    /** Live UI state stream observed by [com.ytmalarm.app.ui.ringing.AlarmRingingActivity]. */
    val ringingUiState: StateFlow<RingingUiState>
        get() = stateHolder.state

    private val serviceJob = SupervisorJob()
    private val serviceScope: CoroutineScope by lazy {
        CoroutineScope(serviceJob + mainDispatcher)
    }

    private var activeSessionJob: Job? = null
    private var activeSkipChannel: Channel<Unit>? = null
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
            ACTION_SKIP_NEXT -> {
                handleSkipNext(startId)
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
        activeSkipChannel?.close()
        activeSkipChannel = null
        alarmAudioOrchestrator.release()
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

        val previousJob = activeSessionJob
        val replacedAlarmId = if (previousJob?.isActive == true) activeAlarmId else NO_ALARM_ID
        previousJob?.cancel()
        activeSessionJob = null
        activeSkipChannel?.close()
        alarmAudioOrchestrator.stop()

        val skipChannel = Channel<Unit>(Channel.CONFLATED)
        activeSkipChannel = skipChannel

        val initialMode = if (alarmId == NO_ALARM_ID) {
            RingingPlaybackMode.Fallback(FallbackReason.SYSTEM_TONE_CONFIGURED)
        } else {
            RingingPlaybackMode.LoadingPlaylist
        }
        val sessionId = stateHolder.startSession(
            alarmId = alarmId,
            label = "",
            durationMinutes = AlarmEntity.DEFAULT_DURATION_MINUTES,
            playbackMode = initialMode,
        )
        activeSessionId = sessionId
        activeAlarmId = alarmId

        val initialNotification = notificationHelper.buildAlarmNotification(
            alarmId = alarmId,
            label = "",
            durationMinutes = AlarmEntity.DEFAULT_DURATION_MINUTES,
            isFadingOut = false,
            contentTextOverride = if (initialMode is RingingPlaybackMode.LoadingPlaylist) {
                getString(R.string.alarm_notification_loading_text)
            } else {
                null
            },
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
            previousJob?.join()
            runAlarmSession(
                sessionId = sessionId,
                alarmId = alarmId,
                skipChannel = skipChannel,
            )
        }
    }

    private suspend fun runAlarmSession(
        sessionId: Long,
        alarmId: Long,
        skipChannel: Channel<Unit>,
    ) {
        if (activeSessionId != sessionId) {
            return
        }

        val alarm = loadAlarmSafely(alarmId)
        if (activeSessionId != sessionId) {
            return
        }

        val label = alarm?.label.orEmpty()
        val durationMinutes = (alarm?.durationMinutes ?: AlarmEntity.DEFAULT_DURATION_MINUTES)
            .coerceIn(AlarmEntity.MIN_DURATION_MINUTES, AlarmEntity.MAX_DURATION_MINUTES)
        val playlistId = alarm?.playlistId
        val playlistTitle = alarm?.playlistTitle
        val shufflePlaylist = alarm?.shufflePlaylist ?: true

        AlarmWakeLockHolder.acquireServiceWakeLock(this@AlarmPlaybackService, durationMinutes)
        stateHolder.updateAlarmMetadata(
            sessionId = sessionId,
            label = label,
            durationMinutes = durationMinutes,
            playlistTitle = playlistTitle,
        )
        notificationHelper.updateNotification(
            notificationHelper.buildAlarmNotification(
                alarmId = alarmId,
                label = label,
                durationMinutes = durationMinutes,
                isFadingOut = false,
                contentTextOverride = if (!playlistId.isNullOrBlank()) {
                    getString(R.string.alarm_notification_loading_text)
                } else {
                    null
                },
            ),
        )

        val request = AlarmPlaybackRequest(
            playlistId = playlistId,
            playlistTitle = playlistTitle,
            shufflePlaylist = shufflePlaylist,
        )

        coroutineScope {
            val playbackJob = launch {
                alarmAudioOrchestrator.runPlayback(
                    request = request,
                    skipRequests = skipChannel,
                    onModeChanged = { mode ->
                        if (activeSessionId == sessionId) {
                            stateHolder.updatePlaybackMode(sessionId, mode)
                            updateNotificationForMode(
                                alarmId = alarmId,
                                label = label,
                                durationMinutes = durationMinutes,
                                mode = mode,
                            )
                        }
                    },
                )
            }

            try {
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
                        alarmAudioOrchestrator.setVolume(volume)
                    },
                )
            } finally {
                playbackJob.cancel()
                if (activeSessionId == sessionId || activeSessionId == NO_SESSION_ID) {
                    alarmAudioOrchestrator.stop()
                }
            }
        }

        // Auto-stop completed naturally after fade-out.
        completeAndShutdown(sessionId = sessionId, alarmId = alarmId)
    }

    private fun handleSkipNext(startId: Int) {
        if (activeSessionId == NO_SESSION_ID) {
            if (!isForegroundStarted) {
                stopSelf(startId)
            }
            return
        }
        activeSkipChannel?.trySend(Unit)
    }

    private fun handleStopAlarm(startId: Int) {
        val sessionId = activeSessionId
        val alarmId = activeAlarmId
        if (sessionId == NO_SESSION_ID) {
            alarmAudioOrchestrator.stop()
            stateHolder.resetToIdle()
            AlarmWakeLockHolder.releaseAll()
            if (isForegroundStarted) {
                exitForeground()
            }
            stopSelf(startId)
            return
        }

        val cancelledJob = activeSessionJob
        activeSessionJob = null
        activeSessionId = NO_SESSION_ID
        activeAlarmId = NO_ALARM_ID
        activeSkipChannel?.close()
        activeSkipChannel = null
        cancelledJob?.cancel()

        // Stop audio and close the lock-screen UI immediately for responsive UX.
        alarmAudioOrchestrator.stop()
        stateHolder.clearSession(sessionId)

        serviceScope.launch {
            cancelledJob?.join()
            if (activeSessionId == NO_SESSION_ID) {
                alarmAudioOrchestrator.stop()
            }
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
        activeSkipChannel?.close()
        activeSkipChannel = null

        alarmAudioOrchestrator.stop()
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

    private fun updateNotificationForMode(
        alarmId: Long,
        label: String,
        durationMinutes: Int,
        mode: RingingPlaybackMode,
    ) {
        val activeState = stateHolder.state.value as? RingingUiState.Active
        if (activeState?.isFadingOut == true) {
            return
        }
        val subtitle = when (mode) {
            RingingPlaybackMode.LoadingPlaylist -> getString(R.string.alarm_notification_loading_text)
            is RingingPlaybackMode.PlayingPlaylist -> {
                if (mode.trackArtist.isNotBlank()) {
                    "${mode.trackTitle} — ${mode.trackArtist}"
                } else {
                    mode.trackTitle
                }
            }
            is RingingPlaybackMode.Fallback -> null
        }
        notificationHelper.updateNotification(
            notificationHelper.buildAlarmNotification(
                alarmId = alarmId,
                label = label,
                durationMinutes = durationMinutes,
                isFadingOut = false,
                contentTextOverride = subtitle,
            ),
        )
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
        const val ACTION_SKIP_NEXT = "com.ytmalarm.app.service.action.SKIP_NEXT"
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

        fun createSkipNextIntent(context: Context): Intent =
            Intent(context, AlarmPlaybackService::class.java).apply {
                action = ACTION_SKIP_NEXT
            }
    }
}
