package com.ytmalarm.app.ui.ringing

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.service.AlarmPlaybackService
import com.ytmalarm.app.service.AlarmPlaybackStateHolder
import com.ytmalarm.app.service.RingingUiState
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Full-screen alarm UI (Pantalla 5) displayed over the lock screen when an alarm fires.
 * Observes `StateFlow<RingingUiState>` exposed from [AlarmPlaybackService] via
 * [AlarmPlaybackStateHolder] and closes automatically on transition back to [RingingUiState.Idle].
 */
@AndroidEntryPoint
class AlarmRingingActivity : ComponentActivity() {

    @Inject
    lateinit var alarmPlaybackStateHolder: AlarmPlaybackStateHolder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWindow()
        enableEdgeToEdge()

        setContent {
            YtmAlarmTheme {
                val ringingState by alarmPlaybackStateHolder.state.collectAsStateWithLifecycle()
                val isIdle = ringingState is RingingUiState.Idle

                BackHandler(enabled = !isIdle) {
                    // Require an explicit tap on DETENER ALARMA to dismiss while ringing.
                }

                LaunchedEffect(isIdle) {
                    if (isIdle) {
                        finishAndRemoveTask()
                    }
                }

                when (val activeState = ringingState) {
                    is RingingUiState.Active -> {
                        AlarmRingingScreen(
                            state = activeState,
                            onStopAlarm = ::stopActiveAlarm,
                            onSkipNext = ::skipToNextTrack,
                        )
                    }
                    RingingUiState.Idle -> Unit
                }
            }
        }
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun stopActiveAlarm() {
        val stopIntent = AlarmPlaybackService.createStopIntent(this)
        try {
            startService(stopIntent)
        } catch (_: Exception) {
            // Service may already be stopped.
        }
        if (alarmPlaybackStateHolder.state.value is RingingUiState.Idle) {
            finishAndRemoveTask()
        }
    }

    private fun skipToNextTrack() {
        val skipIntent = AlarmPlaybackService.createSkipNextIntent(this)
        try {
            startService(skipIntent)
        } catch (_: Exception) {
            // Service may already be stopped.
        }
    }
}
