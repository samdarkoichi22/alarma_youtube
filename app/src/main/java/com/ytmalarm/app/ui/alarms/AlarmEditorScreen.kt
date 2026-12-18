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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ytmalarm.app.R
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.RepeatDays
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import com.ytmalarm.app.ui.ytm.PlaylistPickerSheet
import com.ytmalarm.app.ui.ytm.PlaylistThumbnail
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.math.roundToInt

@Composable
fun AlarmEditorScreen(
    onNavigateBack: () -> Unit,
    onSaved: () -> Unit,
    onTestAlarmPreview: (
        label: String,
        playlistId: String?,
        playlistTitle: String?,
        shufflePlaylist: Boolean,
    ) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlarmEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var showPlaylistPicker by rememberSaveable { mutableStateOf(false) }

    val latestOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(state.isSaved) {
        if (state.isSaved) {
            latestOnSaved()
        }
    }

    val nextTriggerSummary = remember(
        state.isLoaded,
        state.hour,
        state.minute,
        state.repeatDaysBitmask,
        is24Hour,
    ) {
        if (!state.isLoaded) {
            null
        } else {
            val (trigger, now) = viewModel.calculateNextTrigger()
            AlarmTimeFormatter.formatNextTriggerSummary(
                trigger = trigger,
                now = now,
                is24Hour = is24Hour,
            )
        }
    }

    AlarmEditorContent(
        state = state,
        is24Hour = is24Hour,
        nextTriggerSummary = nextTriggerSummary,
        onCancel = onNavigateBack,
        onSave = viewModel::save,
        onTimeChanged = viewModel::onTimeChanged,
        onSelectOneShot = viewModel::onSelectOneShot,
        onSelectRepeatMode = viewModel::onSelectRepeatMode,
        onToggleDay = viewModel::onToggleDay,
        onSelectDurationPreset = viewModel::onSelectDurationPreset,
        onSelectCustomDuration = viewModel::onSelectCustomDuration,
        onCustomDurationChanged = viewModel::onCustomDurationChanged,
        onOpenPlaylistPicker = { showPlaylistPicker = true },
        onUseSystemTone = viewModel::onUseSystemTone,
        onShuffleChanged = viewModel::onShuffleChanged,
        onLabelChanged = viewModel::onLabelChanged,
        onTestAlarm = {
            onTestAlarmPreview(
                state.label,
                state.playlistId,
                state.playlistTitle,
                state.shufflePlaylist,
            )
        },
        modifier = modifier,
    )

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            onPlaylistSelected = { playlist ->
                showPlaylistPicker = false
                viewModel.onPlaylistSelected(playlist)
            },
            onDismiss = { showPlaylistPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorContent(
    state: AlarmEditorUiState,
    is24Hour: Boolean,
    nextTriggerSummary: NextTriggerSummary?,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onTimeChanged: (Int, Int) -> Unit,
    onSelectOneShot: () -> Unit,
    onSelectRepeatMode: () -> Unit,
    onToggleDay: (DayOfWeek) -> Unit,
    onSelectDurationPreset: (Int) -> Unit,
    onSelectCustomDuration: () -> Unit,
    onCustomDurationChanged: (Int) -> Unit,
    onOpenPlaylistPicker: () -> Unit,
    onUseSystemTone: () -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onLabelChanged: (String) -> Unit,
    onTestAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (state.isEditMode) R.string.editor_title_edit else R.string.editor_title_new,
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onCancel) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            color = YtmAlarmColors.TextSecondary,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = onSave,
                        enabled = state.isLoaded && !state.isSaving,
                    ) {
                        Text(
                            text = stringResource(R.string.editor_save),
                            color = if (state.isLoaded && !state.isSaving) {
                                YtmAlarmColors.PrimaryAccent
                            } else {
                                YtmAlarmColors.TextSecondary
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YtmAlarmColors.Background),
            )
        },
    ) { innerPadding ->
        if (!state.isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = YtmAlarmColors.PrimaryAccent)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (state.errorSaving) {
                Text(
                    text = stringResource(R.string.editor_save_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = YtmAlarmColors.WarningAmber,
                )
            }

            // 1. Time Picker
            EditorSectionCard {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    key(state.isLoaded) {
                        val timePickerState = rememberTimePickerState(
                            initialHour = state.hour,
                            initialMinute = state.minute,
                            is24Hour = is24Hour,
                        )
                        val latestOnTimeChanged by rememberUpdatedState(onTimeChanged)
                        LaunchedEffect(timePickerState.hour, timePickerState.minute) {
                            latestOnTimeChanged(timePickerState.hour, timePickerState.minute)
                        }
                        TimePicker(
                            state = timePickerState,
                            colors = TimePickerDefaults.colors(
                                clockDialColor = YtmAlarmColors.SurfaceElevated,
                                clockDialSelectedContentColor = YtmAlarmColors.TextPrimary,
                                clockDialUnselectedContentColor = YtmAlarmColors.TextSecondary,
                                selectorColor = YtmAlarmColors.PrimaryAccent,
                                containerColor = YtmAlarmColors.Surface,
                                periodSelectorBorderColor = YtmAlarmColors.Outline,
                                periodSelectorSelectedContainerColor = YtmAlarmColors.PrimaryAccent,
                                periodSelectorUnselectedContainerColor = YtmAlarmColors.SurfaceElevated,
                                periodSelectorSelectedContentColor = YtmAlarmColors.TextPrimary,
                                periodSelectorUnselectedContentColor = YtmAlarmColors.TextSecondary,
                                timeSelectorSelectedContainerColor = YtmAlarmColors.SurfaceElevated,
                                timeSelectorUnselectedContainerColor = YtmAlarmColors.Background,
                                timeSelectorSelectedContentColor = YtmAlarmColors.PrimaryAccent,
                                timeSelectorUnselectedContentColor = YtmAlarmColors.TextPrimary,
                            ),
                        )
                    }
                }
            }

            // 2. Recurrence
            EditorSectionCard(title = stringResource(R.string.editor_recurrence_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RecurrenceModeButton(
                        text = stringResource(R.string.editor_mode_once),
                        selected = !state.isRepeatMode,
                        onClick = onSelectOneShot,
                        modifier = Modifier.weight(1f),
                    )
                    RecurrenceModeButton(
                        text = stringResource(R.string.editor_mode_repeat),
                        selected = state.isRepeatMode,
                        onClick = onSelectRepeatMode,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (state.isRepeatMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        for (day in DayOfWeek.entries) {
                            val isSelected = RepeatDays.contains(state.repeatDaysBitmask, day)
                            DayCircleButton(
                                shortLabel = day.shortLabel(),
                                fullName = stringResource(day.fullNameRes()),
                                isSelected = isSelected,
                                onClick = { onToggleDay(day) },
                            )
                        }
                    }
                }

                if (nextTriggerSummary != null) {
                    Text(
                        text = formatNextTriggerSentence(nextTriggerSummary),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = YtmAlarmColors.SecondaryAccent,
                    )
                }
            }

            // 3. Auto-stop Duration
            EditorSectionCard(title = stringResource(R.string.editor_duration_title)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in AlarmEditorViewModel.DURATION_PRESETS) {
                        val selected = !state.isCustomDuration && state.durationMinutes == preset
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDurationPreset(preset) },
                            label = {
                                Text(
                                    text = stringResource(R.string.editor_duration_preset, preset),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            },
                            colors = editorFilterChipColors(),
                        )
                    }
                    FilterChip(
                        selected = state.isCustomDuration,
                        onClick = onSelectCustomDuration,
                        label = {
                            Text(
                                text = stringResource(R.string.editor_duration_custom),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        colors = editorFilterChipColors(),
                    )
                }

                if (state.isCustomDuration) {
                    CustomDurationControls(
                        durationMinutes = state.durationMinutes,
                        onDurationChanged = onCustomDurationChanged,
                    )
                }

                Text(
                    text = stringResource(R.string.editor_duration_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = YtmAlarmColors.TextSecondary,
                )
            }

            // 4. YouTube Music Playlist / Tone
            EditorSectionCard(title = stringResource(R.string.editor_music_title)) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenPlaylistPicker),
                    shape = RoundedCornerShape(14.dp),
                    color = YtmAlarmColors.SurfaceElevated,
                    border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.playlistId != null) {
                            PlaylistThumbnail(
                                thumbnailUrl = state.playlistThumbnailUrl,
                                title = state.playlistTitle.orEmpty(),
                                size = 48.dp,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(YtmAlarmColors.Surface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = YtmAlarmColors.WarningAmber,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = state.playlistTitle?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.editor_system_tone_selected),
                                style = MaterialTheme.typography.titleMedium,
                                color = YtmAlarmColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    state.playlistId == null -> stringResource(R.string.editor_tap_to_choose_playlist)
                                    state.playlistTrackCount > 0 -> pluralStringResource(
                                        R.plurals.playlist_track_count,
                                        state.playlistTrackCount,
                                        state.playlistTrackCount,
                                    )
                                    else -> stringResource(R.string.editor_tap_to_change_playlist)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = YtmAlarmColors.TextSecondary,
                            )
                        }

                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = YtmAlarmColors.TextSecondary,
                        )
                    }
                }

                if (state.playlistId != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.editor_shuffle_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = YtmAlarmColors.TextPrimary,
                        )
                        Switch(
                            checked = state.shufflePlaylist,
                            onCheckedChange = onShuffleChanged,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = YtmAlarmColors.TextPrimary,
                                checkedTrackColor = YtmAlarmColors.PrimaryAccent,
                                uncheckedThumbColor = YtmAlarmColors.TextSecondary,
                                uncheckedTrackColor = YtmAlarmColors.SurfaceElevated,
                                uncheckedBorderColor = YtmAlarmColors.Outline,
                            ),
                        )
                    }

                    TextButton(
                        onClick = onUseSystemTone,
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(
                            text = stringResource(R.string.editor_use_system_tone_button),
                            color = YtmAlarmColors.TextSecondary,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.editor_offline_fallback_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = YtmAlarmColors.TextSecondary,
                )
            }

            // 5. Optional Label
            EditorSectionCard(title = stringResource(R.string.editor_label_title)) {
                OutlinedTextField(
                    value = state.label,
                    onValueChange = onLabelChanged,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(text = stringResource(R.string.editor_label_hint))
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YtmAlarmColors.PrimaryAccent,
                        unfocusedBorderColor = YtmAlarmColors.Outline,
                        focusedTextColor = YtmAlarmColors.TextPrimary,
                        unfocusedTextColor = YtmAlarmColors.TextPrimary,
                        cursorColor = YtmAlarmColors.PrimaryAccent,
                        focusedPlaceholderColor = YtmAlarmColors.TextSecondary,
                        unfocusedPlaceholderColor = YtmAlarmColors.TextSecondary,
                    ),
                )
            }

            // 6. Test alarm 15s
            OutlinedButton(
                onClick = onTestAlarm,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = YtmAlarmColors.PrimaryAccent,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.editor_test_alarm_button),
                    color = YtmAlarmColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EditorSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = YtmAlarmColors.Surface,
        border = BorderStroke(1.dp, YtmAlarmColors.Outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = YtmAlarmColors.TextPrimary,
                )
            }
            content()
        }
    }
}

@Composable
private fun RecurrenceModeButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) YtmAlarmColors.PrimaryAccent else YtmAlarmColors.SurfaceElevated,
            contentColor = if (selected) YtmAlarmColors.TextPrimary else YtmAlarmColors.TextSecondary,
        ),
        border = if (selected) null else BorderStroke(1.dp, YtmAlarmColors.Outline),
        modifier = modifier.height(48.dp),
    ) {
        Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DayCircleButton(
    shortLabel: String,
    fullName: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                selected = isSelected
                contentDescription = fullName
            }
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (isSelected) YtmAlarmColors.PrimaryAccent else YtmAlarmColors.SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) YtmAlarmColors.PrimaryAccent else YtmAlarmColors.Outline,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = shortLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isSelected) YtmAlarmColors.TextPrimary else YtmAlarmColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun CustomDurationControls(
    durationMinutes: Int,
    onDurationChanged: (Int) -> Unit,
) {
    var textValue by remember(durationMinutes) { mutableStateOf(durationMinutes.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Slider(
                value = durationMinutes.toFloat(),
                onValueChange = { value ->
                    onDurationChanged(value.roundToInt())
                },
                valueRange = AlarmEntity.MIN_DURATION_MINUTES.toFloat()..AlarmEntity.MAX_DURATION_MINUTES.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = YtmAlarmColors.PrimaryAccent,
                    activeTrackColor = YtmAlarmColors.PrimaryAccent,
                    inactiveTrackColor = YtmAlarmColors.Outline,
                ),
                modifier = Modifier.weight(1f),
            )

            OutlinedTextField(
                value = textValue,
                onValueChange = { raw ->
                    val digitsOnly = raw.filter { it.isDigit() }.take(3)
                    textValue = digitsOnly
                    digitsOnly.toIntOrNull()?.let { parsed ->
                        if (parsed in AlarmEntity.MIN_DURATION_MINUTES..AlarmEntity.MAX_DURATION_MINUTES) {
                            onDurationChanged(parsed)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                suffix = { Text(text = "m", color = YtmAlarmColors.TextSecondary) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YtmAlarmColors.PrimaryAccent,
                    unfocusedBorderColor = YtmAlarmColors.Outline,
                    focusedTextColor = YtmAlarmColors.TextPrimary,
                    unfocusedTextColor = YtmAlarmColors.TextPrimary,
                ),
                modifier = Modifier.width(88.dp),
            )
        }
    }
}

@Composable
private fun editorFilterChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = YtmAlarmColors.PrimaryAccent.copy(alpha = 0.22f),
    selectedLabelColor = YtmAlarmColors.TextPrimary,
    containerColor = YtmAlarmColors.SurfaceElevated,
    labelColor = YtmAlarmColors.TextSecondary,
)

@Composable
private fun formatNextTriggerSentence(summary: NextTriggerSummary): String {
    val timeText = if (summary.formattedTime.periodText != null) {
        "${summary.formattedTime.timeText} ${summary.formattedTime.periodText}"
    } else {
        summary.formattedTime.timeText
    }
    return when (summary.day) {
        NextTriggerDay.Today -> stringResource(R.string.editor_next_trigger_today, timeText)
        NextTriggerDay.Tomorrow -> stringResource(R.string.editor_next_trigger_tomorrow, timeText)
        is NextTriggerDay.Weekday -> {
            val dayName = stringResource(summary.day.dayOfWeek.fullNameRes()).lowercase()
            stringResource(R.string.editor_next_trigger_weekday, dayName, timeText)
        }
    }
}

private fun DayOfWeek.shortLabel(): String = when (this) {
    DayOfWeek.MONDAY -> "L"
    DayOfWeek.TUESDAY -> "M"
    DayOfWeek.WEDNESDAY -> "X"
    DayOfWeek.THURSDAY -> "J"
    DayOfWeek.FRIDAY -> "V"
    DayOfWeek.SATURDAY -> "S"
    DayOfWeek.SUNDAY -> "D"
}

private fun DayOfWeek.fullNameRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.day_monday
    DayOfWeek.TUESDAY -> R.string.day_tuesday
    DayOfWeek.WEDNESDAY -> R.string.day_wednesday
    DayOfWeek.THURSDAY -> R.string.day_thursday
    DayOfWeek.FRIDAY -> R.string.day_friday
    DayOfWeek.SATURDAY -> R.string.day_saturday
    DayOfWeek.SUNDAY -> R.string.day_sunday
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun AlarmEditorContentPreview() {
    val now = ZonedDateTime.now()
    YtmAlarmTheme {
        AlarmEditorContent(
            state = AlarmEditorUiState(
                isLoaded = true,
                hour = 6,
                minute = 30,
                label = "Entrenar",
                repeatDaysBitmask = RepeatDays.fromDays(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                durationMinutes = 5,
                playlistId = "PL1",
                playlistTitle = "Mañanas Chill",
                playlistTrackCount = 48,
            ),
            is24Hour = false,
            nextTriggerSummary = AlarmTimeFormatter.formatNextTriggerSummary(
                trigger = now.plusDays(1).withHour(6).withMinute(30),
                now = now,
                is24Hour = false,
            ),
            onCancel = {},
            onSave = {},
            onTimeChanged = { _, _ -> },
            onSelectOneShot = {},
            onSelectRepeatMode = {},
            onToggleDay = {},
            onSelectDurationPreset = {},
            onSelectCustomDuration = {},
            onCustomDurationChanged = {},
            onOpenPlaylistPicker = {},
            onUseSystemTone = {},
            onShuffleChanged = {},
            onLabelChanged = {},
            onTestAlarm = {},
        )
    }
}
