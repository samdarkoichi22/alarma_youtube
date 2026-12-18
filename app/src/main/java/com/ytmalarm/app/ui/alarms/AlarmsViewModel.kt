package com.ytmalarm.app.ui.alarms

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.NextTriggerCalculator
import com.ytmalarm.app.service.AlarmPlaybackStateHolder
import com.ytmalarm.app.service.RingingUiState
import com.ytmalarm.app.ui.settings.AlarmPermissionsChecker
import com.ytmalarm.app.ui.settings.AlarmPermissionsStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

@Immutable
data class AlarmsUiState(
    val alarms: List<AlarmEntity> = emptyList(),
    val nextTriggerEpochMillis: Long? = null,
    val nowEpochMillis: Long = 0L,
    val isYtmConnected: Boolean = false,
    val permissionsStatus: AlarmPermissionsStatus = AlarmPermissionsStatus(),
    val ringingState: RingingUiState = RingingUiState.Idle,
)

@HiltViewModel
class AlarmsViewModel @Inject constructor(
    private val alarmRepository: AlarmRepository,
    private val sessionStore: SessionStore,
    private val nextTriggerCalculator: NextTriggerCalculator,
    private val alarmPlaybackStateHolder: AlarmPlaybackStateHolder,
    private val permissionsChecker: AlarmPermissionsChecker,
    private val clock: Clock,
) : ViewModel() {

    private val permissionsState = MutableStateFlow(permissionsChecker.check())
    private var lastDeletedAlarm: AlarmEntity? = null

    private val minuteTicker = flow {
        while (true) {
            emit(clock.millis())
            delay(TICK_INTERVAL_MS)
        }
    }

    val uiState: StateFlow<AlarmsUiState> = combine(
        alarmRepository.observeAlarms(),
        sessionStore.observe(),
        alarmPlaybackStateHolder.state,
        permissionsState,
        minuteTicker,
    ) { alarms, session, ringingState, permissions, nowMillis ->
        val nextTrigger = alarms
            .asSequence()
            .filter { it.isEnabled }
            .map { alarm -> nextTriggerCalculator.calculateNextTriggerEpochMillis(alarm) }
            .minOrNull()

        AlarmsUiState(
            alarms = alarms,
            nextTriggerEpochMillis = nextTrigger,
            nowEpochMillis = nowMillis,
            isYtmConnected = session != null,
            permissionsStatus = permissions,
            ringingState = ringingState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = AlarmsUiState(
            nowEpochMillis = clock.millis(),
            permissionsStatus = permissionsState.value,
        ),
    )

    fun refreshPermissions() {
        permissionsState.value = permissionsChecker.check()
    }

    fun toggleAlarm(alarmId: Long, enabled: Boolean) {
        viewModelScope.launch {
            alarmRepository.setAlarmEnabled(alarmId = alarmId, enabled = enabled)
        }
    }

    fun deleteAlarm(alarm: AlarmEntity) {
        lastDeletedAlarm = alarm
        viewModelScope.launch {
            alarmRepository.deleteAlarm(alarm.id)
        }
    }

    fun undoDelete() {
        val deleted = lastDeletedAlarm ?: return
        lastDeletedAlarm = null
        viewModelScope.launch {
            // Reset id to 0L so DefaultAlarmRepository inserts a new row instead of updating a deleted one.
            alarmRepository.saveAlarm(deleted.copy(id = 0L))
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val TICK_INTERVAL_MS = 30_000L
    }
}
