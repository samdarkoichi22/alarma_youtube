package com.ytmalarm.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.service.AlarmPlaybackService
import com.ytmalarm.app.service.AlarmPlaybackStateHolder
import com.ytmalarm.app.service.RingingUiState
import com.ytmalarm.app.ui.navigation.AppNavHost
import com.ytmalarm.app.ui.ringing.AlarmRingingActivity
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var alarmPlaybackStateHolder: AlarmPlaybackStateHolder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val ringingState by alarmPlaybackStateHolder.state.collectAsStateWithLifecycle()
            var lastLaunchedSessionId by rememberSaveable { mutableLongStateOf(-1L) }
            val activeSessionId = (ringingState as? RingingUiState.Active)?.sessionId

            LaunchedEffect(activeSessionId) {
                if (activeSessionId != null && activeSessionId != lastLaunchedSessionId) {
                    lastLaunchedSessionId = activeSessionId
                    openRingingActivity()
                }
            }

            YtmAlarmTheme {
                AppNavHost(
                    onOpenRingingScreen = ::openRingingActivity,
                    onStopRingingAlarm = ::stopRingingAlarm,
                    onStartAlarmPreview = ::startAlarmPreview,
                    onStartOfflineFallbackTest = ::startOfflineFallbackTest,
                )
            }
        }
    }

    private fun openRingingActivity() {
        val intent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun stopRingingAlarm() {
        try {
            startService(AlarmPlaybackService.createStopIntent(this))
        } catch (_: Exception) {
            // Service may already be stopped.
        }
    }

    private fun startAlarmPreview(
        label: String,
        playlistId: String?,
        playlistTitle: String?,
        shufflePlaylist: Boolean,
    ) {
        val effectiveLabel = label.ifBlank { getString(R.string.editor_test_alarm_default_label) }
        val intent = AlarmPlaybackService.createPreviewIntent(
            context = this,
            label = effectiveLabel,
            playlistId = playlistId,
            playlistTitle = playlistTitle,
            shufflePlaylist = shufflePlaylist,
        )
        ContextCompat.startForegroundService(this, intent)
    }

    private fun startOfflineFallbackTest() {
        val intent = AlarmPlaybackService.createOfflineFallbackTestIntent(
            context = this,
            label = getString(R.string.settings_fallback_test_label),
        )
        ContextCompat.startForegroundService(this, intent)
    }
}
