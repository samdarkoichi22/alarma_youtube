package com.ytmalarm.app.ui.alarms

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.R
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.RepeatDays
import com.ytmalarm.app.service.RingingUiState
import com.ytmalarm.app.ui.settings.AlarmPermissionsStatus
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import kotlinx.coroutines.launch
import java.time.DayOfWeek

@Composable
fun AlarmsScreen(
    onCreateAlarm: () -> Unit,
    onEditAlarm: (Long) -> Unit,
    onOpenYtmAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlarmsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    AlarmsContent(
        state = state,
        is24Hour = is24Hour,
        onCreateAlarm = onCreateAlarm,
        onEditAlarm = onEditAlarm,
        onToggleAlarm = viewModel::toggleAlarm,
        onDeleteAlarm = viewModel::deleteAlarm,
        onUndoDelete = viewModel::undoDelete,
        onOpenYtmAccount = onOpenYtmAccount,
        onOpenSettings = onOpenSettings,
        onOpenRingingScreen = onOpenRingingScreen,
        onStopRingingAlarm = onStopRingingAlarm,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmsContent(
    state: AlarmsUiState,
    is24Hour: Boolean,
    onCreateAlarm: () -> Unit,
    onEditAlarm: (Long) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onDeleteAlarm: (AlarmEntity) -> Unit,
    onUndoDelete: () -> Unit,
    onOpenYtmAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val deletedMessage = stringResource(R.string.alarms_deleted_snackbar)
    val undoLabel = stringResource(R.string.alarms_undo_action)

    val triggerDeleteWithUndo: (AlarmEntity) -> Unit = { alarm ->
        onDeleteAlarm(alarm)
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = deletedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoDelete()
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AlarmsTopBar(
                nextTriggerEpochMillis = state.nextTriggerEpochMillis,
                nowEpochMillis = state.nowEpochMillis,
                isYtmConnected = state.isYtmConnected,
                hasMissingPermissions = !state.permissionsStatus.allGranted,
                onOpenYtmAccount = onOpenYtmAccount,
                onOpenSettings = onOpenSettings,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateAlarm,
                containerColor = YtmAlarmColors.PrimaryAccent,
                contentColor = YtmAlarmColors.TextPrimary,
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.alarms_create_fab_description),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.ringingState is RingingUiState.Active) {
                RingingActiveBanner(
                    onOpenRingingScreen = onOpenRingingScreen,
                    onStopRingingAlarm = onStopRingingAlarm,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (!state.permissionsStatus.allGranted) {
                MissingPermissionsBanner(
                    missingCount = state.permissionsStatus.missingCount,
                    onConfigureClick = onOpenSettings,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (state.alarms.isEmpty()) {
                EmptyAlarmsState(
                    onCreateAlarm = onCreateAlarm,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = state.alarms, key = { it.id }) { alarm ->
                        SwipeableAlarmCard(
                            alarm = alarm,
                            is24Hour = is24Hour,
                            onClick = { onEditAlarm(alarm.id) },
                            onToggle = { enabled -> onToggleAlarm(alarm.id, enabled) },
                            onDelete = { triggerDeleteWithUndo(alarm) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmsTopBar(
    nextTriggerEpochMillis: Long?,
    nowEpochMillis: Long,
    isYtmConnected: Boolean,
    hasMissingPermissions: Boolean,
    onOpenYtmAccount: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val subtitle = if (nextTriggerEpochMillis == null) {
        stringResource(R.string.alarms_next_none)
    } else {
        when (val delta = AlarmTimeFormatter.formatNextAlarmDelta(nextTriggerEpochMillis, nowEpochMillis)) {
            NextAlarmDelta.LessThanOneMinute -> stringResource(R.string.alarms_next_less_than_minute)
            is NextAlarmDelta.Minutes -> stringResource(R.string.alarms_next_minutes, delta.minutes)
            is NextAlarmDelta.HoursMinutes ->
                stringResource(R.string.alarms_next_hours_minutes, delta.hours, delta.minutes)
            is NextAlarmDelta.DaysHours ->
                stringResource(R.string.alarms_next_days_hours, delta.days, delta.hours)
        }
    }

    TopAppBar(
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = YtmAlarmColors.TextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = if (nextTriggerEpochMillis != null) {
                        YtmAlarmColors.SecondaryAccent
                    } else {
                        YtmAlarmColors.TextSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            IconButton(onClick = onOpenYtmAccount) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = stringResource(
                            if (isYtmConnected) {
                                R.string.alarms_ytm_connected_description
                            } else {
                                R.string.alarms_ytm_disconnected_description
                            },
                        ),
                        tint = YtmAlarmColors.TextPrimary,
                    )
                    StatusDot(
                        color = if (isYtmConnected) {
                            YtmAlarmColors.SecondaryAccent
                        } else {
                            YtmAlarmColors.WarningAmber
                        },
                    )
                }
            }
            IconButton(onClick = onOpenSettings) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.alarms_settings_description),
                        tint = YtmAlarmColors.TextPrimary,
                    )
                    if (hasMissingPermissions) {
                        StatusDot(color = YtmAlarmColors.WarningAmber)
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = YtmAlarmColors.Background),
    )
}

@Composable
private fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun RingingActiveBanner(
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = YtmAlarmColors.PrimaryAccent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, YtmAlarmColors.PrimaryAccent),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    text = stringResource(R.string.alarms_ringing_banner_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = YtmAlarmColors.TextPrimary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenRingingScreen,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.alarms_ringing_open_button))
                }
                Button(
                    onClick = onStopRingingAlarm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YtmAlarmColors.PrimaryAccent,
                        contentColor = YtmAlarmColors.TextPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.alarm_notification_action_stop))
                }
            }
        }
    }
}

@Composable
private fun MissingPermissionsBanner(
    missingCount: Int,
    onConfigureClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = YtmAlarmColors.WarningAmber.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, YtmAlarmColors.WarningAmber.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = YtmAlarmColors.WarningAmber,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.alarms_permissions_banner_text, missingCount),
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onConfigureClick) {
                Text(
                    text = stringResource(R.string.alarms_permissions_configure),
                    color = YtmAlarmColors.WarningAmber,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableAlarmCard(
    alarm: AlarmEntity,
    is24Hour: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(YtmAlarmColors.PrimaryAccent.copy(alpha = 0.22f))
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.alarms_delete_description),
                    tint = YtmAlarmColors.PrimaryAccent,
                )
            }
        },
    ) {
        AlarmCard(
            alarm = alarm,
            is24Hour = is24Hour,
            onClick = onClick,
            onToggle = onToggle,
            onDelete = onDelete,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmCard(
    alarm: AlarmEntity,
    is24Hour: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formattedTime = remember(alarm.hour, alarm.minute, is24Hour) {
        AlarmTimeFormatter.formatTime(alarm.hour, alarm.minute, is24Hour)
    }
    val cardAlpha = if (alarm.isEnabled) 1f else 0.62f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = YtmAlarmColors.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (alarm.isEnabled) YtmAlarmColors.Outline else YtmAlarmColors.Outline.copy(alpha = 0.6f),
        ),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .alpha(cardAlpha),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = formattedTime.timeText,
                        style = MaterialTheme.typography.headlineLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                    if (formattedTime.periodText != null) {
                        Text(
                            text = formattedTime.periodText,
                            style = MaterialTheme.typography.titleMedium,
                            color = YtmAlarmColors.TextSecondary,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.alarms_delete_description),
                            tint = YtmAlarmColors.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Switch(
                        checked = alarm.isEnabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = YtmAlarmColors.TextPrimary,
                            checkedTrackColor = YtmAlarmColors.PrimaryAccent,
                            uncheckedThumbColor = YtmAlarmColors.TextSecondary,
                            uncheckedTrackColor = YtmAlarmColors.SurfaceElevated,
                            uncheckedBorderColor = YtmAlarmColors.Outline,
                        ),
                    )
                }
            }

            if (alarm.label.isNotBlank()) {
                Text(
                    text = alarm.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = YtmAlarmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (alarm.repeatDaysBitmask == RepeatDays.NONE) {
                    AlarmMetaChip(text = stringResource(R.string.alarms_chip_once))
                } else {
                    RepeatDaysChip(bitmask = alarm.repeatDaysBitmask)
                }

                AlarmMetaChip(
                    icon = Icons.Rounded.HourglassBottom,
                    text = stringResource(R.string.alarms_chip_duration, alarm.durationMinutes),
                )

                AlarmMetaChip(
                    icon = Icons.Rounded.MusicNote,
                    text = alarm.playlistTitle?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.alarms_chip_system_tone),
                    iconTint = if (alarm.playlistId != null) {
                        YtmAlarmColors.PrimaryAccent
                    } else {
                        YtmAlarmColors.TextSecondary
                    },
                )
            }
        }
    }
}

@Composable
private fun RepeatDaysChip(
    bitmask: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = YtmAlarmColors.SurfaceElevated,
        border = BorderStroke(1.dp, YtmAlarmColors.Outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (day in DayOfWeek.entries) {
                val active = RepeatDays.contains(bitmask, day)
                Text(
                    text = day.shortSpanishLetter(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (active) YtmAlarmColors.PrimaryAccent else YtmAlarmColors.TextSecondary.copy(alpha = 0.5f),
                )
            }
        }
    }
}

@Composable
private fun AlarmMetaChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = YtmAlarmColors.TextSecondary,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = YtmAlarmColors.SurfaceElevated,
        border = BorderStroke(1.dp, YtmAlarmColors.Outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = YtmAlarmColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyAlarmsState(
    onCreateAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = YtmAlarmColors.Surface,
            border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            modifier = Modifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = YtmAlarmColors.PrimaryAccent,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.alarms_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = YtmAlarmColors.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.alarms_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = YtmAlarmColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onCreateAlarm,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = YtmAlarmColors.PrimaryAccent,
                contentColor = YtmAlarmColors.TextPrimary,
            ),
            modifier = Modifier.height(52.dp),
        ) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.alarms_empty_cta))
        }
    }
}

private fun DayOfWeek.shortSpanishLetter(): String = when (this) {
    DayOfWeek.MONDAY -> "L"
    DayOfWeek.TUESDAY -> "M"
    DayOfWeek.WEDNESDAY -> "X"
    DayOfWeek.THURSDAY -> "J"
    DayOfWeek.FRIDAY -> "V"
    DayOfWeek.SATURDAY -> "S"
    DayOfWeek.SUNDAY -> "D"
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun AlarmsContentPreview() {
    YtmAlarmTheme {
        AlarmsContent(
            state = AlarmsUiState(
                alarms = listOf(
                    AlarmEntity(
                        id = 1L,
                        hour = 6,
                        minute = 30,
                        label = "Entrenar",
                        isEnabled = true,
                        repeatDaysBitmask = RepeatDays.fromDays(
                            DayOfWeek.MONDAY,
                            DayOfWeek.TUESDAY,
                            DayOfWeek.WEDNESDAY,
                            DayOfWeek.THURSDAY,
                            DayOfWeek.FRIDAY,
                        ),
                        durationMinutes = 5,
                        playlistId = "PL1",
                        playlistTitle = "Mañanas Chill",
                    ),
                    AlarmEntity(
                        id = 2L,
                        hour = 8,
                        minute = 0,
                        label = "",
                        isEnabled = false,
                        repeatDaysBitmask = RepeatDays.NONE,
                        durationMinutes = 10,
                        playlistId = null,
                        playlistTitle = null,
                    ),
                ),
                nextTriggerEpochMillis = 24_120_000L,
                nowEpochMillis = 0L,
                isYtmConnected = true,
                permissionsStatus = AlarmPermissionsStatus(batteryOptimizationIgnored = false),
            ),
            is24Hour = false,
            onCreateAlarm = {},
            onEditAlarm = {},
            onToggleAlarm = { _, _ -> },
            onDeleteAlarm = {},
            onUndoDelete = {},
            onOpenYtmAccount = {},
            onOpenSettings = {},
            onOpenRingingScreen = {},
            onStopRingingAlarm = {},
        )
    }
}
