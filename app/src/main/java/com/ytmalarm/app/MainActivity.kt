package com.ytmalarm.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.service.AlarmPlaybackService
import com.ytmalarm.app.service.AlarmRingingState
import com.ytmalarm.app.ui.navigation.AppNavHost
import com.ytmalarm.app.ui.ringing.AlarmRingingActivity
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: Phase2TestViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YtmAlarmTheme {
                AppNavHost(
                    homeContent = { onOpenYtmAccount ->
                        Phase2TestScreen(
                            viewModel = viewModel,
                            onOpenExactAlarmSettings = ::openExactAlarmSettings,
                            onOpenFullScreenIntentSettings = ::openFullScreenIntentSettings,
                            onOpenRingingScreen = ::openRingingActivity,
                            onStopRingingAlarm = ::stopRingingAlarm,
                            onOpenYtmAccount = onOpenYtmAccount,
                        )
                    },
                )
            }
        }
    }

    private fun openExactAlarmSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
        } else {
            buildAppDetailsIntent()
        }
        startSettingsSafely(intent)
    }

    private fun openFullScreenIntentSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:$packageName")
            }
        } else {
            buildAppDetailsIntent()
        }
        startSettingsSafely(intent)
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

    private fun startSettingsSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(buildAppDetailsIntent())
            } catch (_: Exception) {
                // No settings handler available on device.
            }
        }
    }

    private fun buildAppDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
}

@Composable
private fun Phase2TestScreen(
    viewModel: Phase2TestViewModel,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    onOpenYtmAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val testAlarmLabel = stringResource(R.string.phase2_test_alarm_label)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.refreshPermissions(notificationsGranted = granted)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions(notificationsGranted = hasNotificationPermission(context))
    }

    // Automatically open AlarmRingingActivity once per ringing session if the app is in foreground.
    var lastLaunchedSessionId by rememberSaveable { mutableLongStateOf(-1L) }
    val latestOnOpenRingingScreen by rememberUpdatedState(onOpenRingingScreen)
    val activeSessionId = (state.ringingState as? AlarmRingingState.Active)?.sessionId
    LaunchedEffect(activeSessionId) {
        if (activeSessionId != null && activeSessionId != lastLaunchedSessionId) {
            lastLaunchedSessionId = activeSessionId
            latestOnOpenRingingScreen()
        }
    }

    Phase2TestContent(
        state = state,
        onRequestNotificationPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onOpenExactAlarmSettings = onOpenExactAlarmSettings,
        onOpenFullScreenIntentSettings = onOpenFullScreenIntentSettings,
        onScheduleTestAlarm = { viewModel.scheduleTestAlarmIn15Seconds(testAlarmLabel) },
        onCancelTestAlarm = viewModel::cancelTestAlarm,
        onOpenRingingScreen = onOpenRingingScreen,
        onStopRingingAlarm = onStopRingingAlarm,
        onOpenYtmAccount = onOpenYtmAccount,
        modifier = modifier,
    )
}

@Composable
fun Phase2TestContent(
    state: Phase2TestUiState,
    onRequestNotificationPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onScheduleTestAlarm: () -> Unit,
    onCancelTestAlarm: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    onOpenYtmAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.phase2_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = YtmAlarmColors.TextPrimary,
                )
                Text(
                    text = stringResource(R.string.phase2_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = YtmAlarmColors.TextSecondary,
                )
            }

            if (state.ringingState is AlarmRingingState.Active) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = YtmAlarmColors.PrimaryAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, YtmAlarmColors.PrimaryAccent),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = YtmAlarmColors.PrimaryAccent,
                            )
                            Text(
                                text = stringResource(R.string.phase2_ringing_banner_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = YtmAlarmColors.TextPrimary,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onOpenRingingScreen,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = stringResource(R.string.phase2_open_ringing_button))
                            }
                            Button(
                                onClick = onStopRingingAlarm,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YtmAlarmColors.PrimaryAccent,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = stringResource(R.string.alarm_notification_action_stop))
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = YtmAlarmColors.Surface,
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.phase2_permissions_header),
                        style = MaterialTheme.typography.titleMedium,
                        color = YtmAlarmColors.TextPrimary,
                    )

                    PermissionStatusRow(
                        label = stringResource(R.string.phase2_permission_notifications),
                        isGranted = state.notificationsGranted,
                        onActionClick = onRequestNotificationPermission,
                    )
                    PermissionStatusRow(
                        label = stringResource(R.string.phase2_permission_exact_alarm),
                        isGranted = state.exactAlarmsGranted,
                        onActionClick = onOpenExactAlarmSettings,
                    )
                    PermissionStatusRow(
                        label = stringResource(R.string.phase2_permission_full_screen),
                        isGranted = state.fullScreenIntentGranted,
                        onActionClick = onOpenFullScreenIntentSettings,
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenYtmAccount,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = YtmAlarmColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.phase3_open_account_button),
                    color = YtmAlarmColors.TextPrimary,
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = YtmAlarmColors.Surface,
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.phase2_test_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtmAlarmColors.TextSecondary,
                    )

                    Button(
                        onClick = onScheduleTestAlarm,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YtmAlarmColors.PrimaryAccent,
                            contentColor = YtmAlarmColors.TextPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.phase2_test_button),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }

                    if (state.testAlarm?.isEnabled == true) {
                        OutlinedButton(
                            onClick = onCancelTestAlarm,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(text = stringResource(R.string.phase2_cancel_test_button))
                        }
                    }

                    if (state.statusMessage != null) {
                        Text(
                            text = state.statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.isStatusError) {
                                YtmAlarmColors.WarningAmber
                            } else {
                                YtmAlarmColors.SecondaryAccent
                            },
                        )
                    }

                    val testAlarm = state.testAlarm
                    if (testAlarm != null) {
                        val roomStatus = if (testAlarm.isEnabled) {
                            "Activa en Room (id=${testAlarm.id}, duración=${testAlarm.durationMinutes} min)"
                        } else {
                            "Desactivada en Room tras finalizar (Solo hoy, id=${testAlarm.id})"
                        }
                        Text(
                            text = roomStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = YtmAlarmColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    isGranted: Boolean,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (isGranted) YtmAlarmColors.SecondaryAccent else YtmAlarmColors.WarningAmber,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.TextPrimary,
            )
        }

        if (isGranted) {
            Text(
                text = stringResource(R.string.phase2_permission_ok),
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.SecondaryAccent,
            )
        } else {
            TextButton(onClick = onActionClick) {
                Text(
                    text = stringResource(R.string.phase2_permission_grant),
                    color = YtmAlarmColors.WarningAmber,
                )
            }
        }
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun Phase2TestContentPreview() {
    YtmAlarmTheme {
        Phase2TestContent(
            state = Phase2TestUiState(
                notificationsGranted = true,
                exactAlarmsGranted = false,
                fullScreenIntentGranted = true,
                statusMessage = "Activa el permiso de Alarmas exactas para programar la prueba.",
                isStatusError = true,
            ),
            onRequestNotificationPermission = {},
            onOpenExactAlarmSettings = {},
            onOpenFullScreenIntentSettings = {},
            onScheduleTestAlarm = {},
            onCancelTestAlarm = {},
            onOpenRingingScreen = {},
            onStopRingingAlarm = {},
            onOpenYtmAccount = {},
        )
    }
}
