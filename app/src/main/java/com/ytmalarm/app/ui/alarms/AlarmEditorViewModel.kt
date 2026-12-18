package com.ytmalarm.app.ui.alarms

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ytmalarm.app.core.database.dao.PlaylistDao
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.NextTriggerCalculator
import com.ytmalarm.app.data.alarm.RepeatDays
import com.ytmalarm.app.ui.navigation.AlarmEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

@Immutable
data class AlarmEditorUiState(
    val alarmId: Long? = null,
    val isEditMode: Boolean = false,
    val isLoaded: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val label: String = "",
    val repeatDaysBitmask: Int = RepeatDays.NONE,
    val durationMinutes: Int = AlarmEntity.DEFAULT_DURATION_MINUTES,
    val isCustomDuration: Boolean = false,
    val playlistId: String? = null,
    val playlistTitle: String? = null,
    val playlistThumbnailUrl: String? = null,
    val playlistTrackCount: Int = 0,
    val shufflePlaylist: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val errorSaving: Boolean = false,
) {
    val isRepeatMode: Boolean
        get() = repeatDaysBitmask != RepeatDays.NONE
}

@HiltViewModel
class AlarmEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val alarmRepository: AlarmRepository,
    private val playlistDao: PlaylistDao,
    private val nextTriggerCalculator: NextTriggerCalculator,
    private val clock: Clock,
) : ViewModel() {

    private val routeAlarmId: Long? = extractAlarmId(savedStateHandle)

    private val _uiState = MutableStateFlow(
        AlarmEditorUiState(
            alarmId = routeAlarmId,
            isEditMode = routeAlarmId != null,
        ),
    )
    val uiState: StateFlow<AlarmEditorUiState> = _uiState.asStateFlow()

    private var createdAtEpochMs: Long = 0L

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        val targetId = routeAlarmId
        if (targetId == null) {
            val defaultTime = clock.instant().atZone(ZoneId.systemDefault()).plusMinutes(5)
            _uiState.update {
                it.copy(
                    isLoaded = true,
                    hour = defaultTime.hour,
                    minute = defaultTime.minute,
                )
            }
            return
        }

        viewModelScope.launch {
            val existing = alarmRepository.getAlarm(targetId)
            if (existing == null) {
                _uiState.update { it.copy(isLoaded = true, isEditMode = false, alarmId = null) }
                return@launch
            }
            createdAtEpochMs = existing.createdAtEpochMs
            val cachedPlaylist = existing.playlistId?.let { id -> playlistDao.getById(id) }
            _uiState.update {
                it.copy(
                    alarmId = existing.id,
                    isEditMode = true,
                    isLoaded = true,
                    hour = existing.hour,
                    minute = existing.minute,
                    label = existing.label,
                    repeatDaysBitmask = existing.repeatDaysBitmask,
                    durationMinutes = existing.durationMinutes,
                    isCustomDuration = existing.durationMinutes !in DURATION_PRESETS,
                    playlistId = existing.playlistId,
                    playlistTitle = cachedPlaylist?.title ?: existing.playlistTitle,
                    playlistThumbnailUrl = cachedPlaylist?.thumbnailUrl,
                    playlistTrackCount = cachedPlaylist?.trackCount ?: 0,
                    shufflePlaylist = existing.shufflePlaylist,
                )
            }
        }
    }

    fun calculateNextTrigger(): Pair<ZonedDateTime, ZonedDateTime> {
        val state = _uiState.value
        val zone = ZoneId.systemDefault()
        val now = clock.instant().atZone(zone)
        val trigger = nextTriggerCalculator.calculateNextTrigger(
            hour = state.hour,
            minute = state.minute,
            repeatDaysBitmask = state.repeatDaysBitmask,
            zoneId = zone,
        )
        return trigger to now
    }

    fun onTimeChanged(hour: Int, minute: Int) {
        _uiState.update {
            it.copy(
                hour = hour.coerceIn(0, 23),
                minute = minute.coerceIn(0, 59),
            )
        }
    }

    fun onSelectOneShot() {
        _uiState.update { it.copy(repeatDaysBitmask = RepeatDays.NONE) }
    }

    fun onSelectRepeatMode() {
        _uiState.update { current ->
            val updatedBitmask = if (current.repeatDaysBitmask == RepeatDays.NONE) {
                DEFAULT_WEEKDAYS_MASK
            } else {
                current.repeatDaysBitmask
            }
            current.copy(repeatDaysBitmask = updatedBitmask)
        }
    }

    fun onToggleDay(dayOfWeek: DayOfWeek) {
        _uiState.update { current ->
            val toggled = current.repeatDaysBitmask xor RepeatDays.bitFor(dayOfWeek)
            current.copy(repeatDaysBitmask = toggled)
        }
    }

    fun onSelectDurationPreset(minutes: Int) {
        val safeMinutes = minutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        _uiState.update {
            it.copy(
                durationMinutes = safeMinutes,
                isCustomDuration = false,
            )
        }
    }

    fun onSelectCustomDuration() {
        _uiState.update { it.copy(isCustomDuration = true) }
    }

    fun onCustomDurationChanged(minutes: Int) {
        val safeMinutes = minutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        _uiState.update {
            it.copy(
                durationMinutes = safeMinutes,
                isCustomDuration = true,
            )
        }
    }

    fun onPlaylistSelected(playlist: CachedPlaylistEntity) {
        _uiState.update {
            it.copy(
                playlistId = playlist.playlistId,
                playlistTitle = playlist.title,
                playlistThumbnailUrl = playlist.thumbnailUrl,
                playlistTrackCount = playlist.trackCount,
            )
        }
    }

    fun onUseSystemTone() {
        _uiState.update {
            it.copy(
                playlistId = null,
                playlistTitle = null,
                playlistThumbnailUrl = null,
                playlistTrackCount = 0,
            )
        }
    }

    fun onShuffleChanged(shuffle: Boolean) {
        _uiState.update { it.copy(shufflePlaylist = shuffle) }
    }

    fun onLabelChanged(label: String) {
        _uiState.update { it.copy(label = label.take(MAX_LABEL_LENGTH)) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || !current.isLoaded) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorSaving = false) }
            try {
                val entity = AlarmEntity(
                    id = current.alarmId ?: 0L,
                    hour = current.hour,
                    minute = current.minute,
                    label = current.label.trim(),
                    isEnabled = true,
                    repeatDaysBitmask = current.repeatDaysBitmask,
                    durationMinutes = current.durationMinutes.coerceIn(
                        AlarmEntity.MIN_DURATION_MINUTES,
                        AlarmEntity.MAX_DURATION_MINUTES,
                    ),
                    playlistId = current.playlistId,
                    playlistTitle = current.playlistTitle,
                    shufflePlaylist = current.shufflePlaylist,
                    createdAtEpochMs = createdAtEpochMs,
                )
                alarmRepository.saveAlarm(entity)
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, errorSaving = true) }
            }
        }
    }

    companion object {
        val DURATION_PRESETS = listOf(1, 3, 5, 10, 15)
        private const val MAX_LABEL_LENGTH = 60
        private val DEFAULT_WEEKDAYS_MASK = RepeatDays.fromDays(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        )

        private fun extractAlarmId(savedStateHandle: SavedStateHandle): Long? {
            val rawId = try {
                savedStateHandle.toRoute<AlarmEditorRoute>().alarmId
            } catch (_: RuntimeException) {
                savedStateHandle.get<Long>("alarmId") ?: AlarmEditorRoute.NO_ALARM_ID
            }
            return rawId.takeIf { it > 0L }
        }
    }
}
