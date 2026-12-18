package com.ytmalarm.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.R
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onTestOfflineFallback: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.refreshPermissions()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    SettingsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onRequestNotifications = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                SystemSettingsIntents.openNotificationSettings(context)
            }
        },
        onOpenExactAlarmSettings = { SystemSettingsIntents.openExactAlarmSettings(context) },
        onOpenFullScreenIntentSettings = { SystemSettingsIntents.openFullScreenIntentSettings(context) },
        onOpenBatteryOptimizationSettings = { SystemSettingsIntents.openBatteryOptimizationSettings(context) },
        onTestOfflineFallback = onTestOfflineFallback,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onNavigateBack: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenFullScreenIntentSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onTestOfflineFallback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                            tint = YtmAlarmColors.TextPrimary,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YtmAlarmColors.Background),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = YtmAlarmColors.Surface,
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_permissions_header),
                        style = MaterialTheme.typography.titleMedium,
                        color = YtmAlarmColors.TextPrimary,
                    )

                    DiagnosticPermissionRow(
                        title = stringResource(R.string.settings_permission_notifications),
                        description = stringResource(R.string.settings_permission_notifications_desc),
                        isGranted = state.permissions.notificationsGranted,
                        onActionClick = onRequestNotifications,
                    )
                    DiagnosticPermissionRow(
                        title = stringResource(R.string.settings_permission_exact_alarm),
                        description = stringResource(R.string.settings_permission_exact_alarm_desc),
                        isGranted = state.permissions.exactAlarmsGranted,
                        onActionClick = onOpenExactAlarmSettings,
                    )
                    DiagnosticPermissionRow(
                        title = stringResource(R.string.settings_permission_full_screen),
                        description = stringResource(R.string.settings_permission_full_screen_desc),
                        isGranted = state.permissions.fullScreenIntentGranted,
                        onActionClick = onOpenFullScreenIntentSettings,
                    )
                    DiagnosticPermissionRow(
                        title = stringResource(R.string.settings_permission_battery),
                        description = stringResource(R.string.settings_permission_battery_desc),
                        isGranted = state.permissions.batteryOptimizationIgnored,
                        onActionClick = onOpenBatteryOptimizationSettings,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = YtmAlarmColors.Surface,
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_fallback_test_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = YtmAlarmColors.TextPrimary,
                    )
                    Text(
                        text = stringResource(R.string.settings_fallback_test_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtmAlarmColors.TextSecondary,
                    )
                    Button(
                        onClick = onTestOfflineFallback,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YtmAlarmColors.WarningAmber,
                            contentColor = YtmAlarmColors.Background,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryAlert,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_fallback_test_button),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticPermissionRow(
    title: String,
    description: String,
    isGranted: Boolean,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (isGranted) YtmAlarmColors.SecondaryAccent else YtmAlarmColors.WarningAmber,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = YtmAlarmColors.TextPrimary,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.TextSecondary,
            )
        }
        if (isGranted) {
            Text(
                text = stringResource(R.string.settings_permission_ok),
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.SecondaryAccent,
            )
        } else {
            TextButton(onClick = onActionClick) {
                Text(
                    text = stringResource(R.string.settings_permission_fix),
                    color = YtmAlarmColors.WarningAmber,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun SettingsContentPreview() {
    YtmAlarmTheme {
        SettingsContent(
            state = SettingsUiState(
                permissions = AlarmPermissionsStatus(
                    notificationsGranted = true,
                    exactAlarmsGranted = true,
                    fullScreenIntentGranted = false,
                    batteryOptimizationIgnored = false,
                ),
            ),
            onNavigateBack = {},
            onRequestNotifications = {},
            onOpenExactAlarmSettings = {},
            onOpenFullScreenIntentSettings = {},
            onOpenBatteryOptimizationSettings = {},
            onTestOfflineFallback = {},
        )
    }
}
