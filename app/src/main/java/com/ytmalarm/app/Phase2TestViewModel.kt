package com.ytmalarm.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.RepeatDays
import com.ytmalarm.app.service.AlarmNotificationHelper
import com.ytmalarm.app.service.AlarmPlaybackStateHolder
import com.ytmalarm.app.service.AlarmRingingState
import com.ytmalarm.app.service.AlarmScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class Phase2TestUiState(
    val notificationsGranted: Boolean = true,
    val exactAlarmsGranted: Boolean = true,
    val fullScreenIntentGranted: Boolean = true,
    val testAlarm: AlarmEntity? = null,
    val scheduledTriggerTimeText: String? = null,
    val statusMessage: String? = null,
    val isStatusError: Boolean = false,
    val ringingState: AlarmRingingState = AlarmRingingState.Idle,
)

@HiltViewModel
class Phase2TestViewModel @Inject constructor(
    private val alarmRepository: AlarmRepository,
    private val alarmScheduler: AlarmScheduler,
    private val alarmPlaybackStateHolder: AlarmPlaybackStateHolder,
    private val alarmNotificationHelper: AlarmNotificationHelper,
    private val clock: Clock,
) : ViewModel() {

    private val testAlarmId = MutableStateFlow<Long?>(null)
    private val localState = MutableStateFlow(LocalState())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val observedTestAlarm: StateFlow<AlarmEntity?> = testAlarmId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else alarmRepository.observeAlarm(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )

    val uiState: StateFlow<Phase2TestUiState> = combine(
        localState,
        observedTestAlarm,
        alarmPlaybackStateHolder.state,
    ) { local, alarm, ringing ->
        Phase2TestUiState(
            notificationsGranted = local.notificationsGranted,
            exactAlarmsGranted = local.exactAlarmsGranted,
            fullScreenIntentGranted = local.fullScreenIntentGranted,
            testAlarm = alarm,
            scheduledTriggerTimeText = local.scheduledTriggerTimeText,
            statusMessage = local.statusMessage,
            isStatusError = local.isStatusError,
            ringingState = ringing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = Phase2TestUiState(),
    )

    fun refreshPermissions(notificationsGranted: Boolean) {
        val exactGranted = alarmScheduler.canScheduleExactAlarms()
        val fullScreenGranted = alarmNotificationHelper.canUseFullScreenIntent()
        localState.update { current ->
            current.copy(
                notificationsGranted = notificationsGranted,
                exactAlarmsGranted = exactGranted,
                fullScreenIntentGranted = fullScreenGranted,
            )
        }
    }

    fun scheduleTestAlarmIn15Seconds(label: String) {
        viewModelScope.launch {
            if (!alarmScheduler.canScheduleExactAlarms()) {
                localState.update { current ->
                    current.copy(
                        exactAlarmsGranted = false,
                        statusMessage = "Activa el permiso de Alarmas exactas para programar la prueba.",
                        isStatusError = true,
                    )
                }
                return@launch
            }

            val triggerInstant = clock.instant().plusSeconds(TEST_ALARM_DELAY_SECONDS)
            val triggerZoned = triggerInstant.atZone(ZoneId.systemDefault())
            val existingId = testAlarmId.value ?: 0L

            val entity = AlarmEntity(
                id = existingId,
                hour = triggerZoned.hour,
                minute = triggerZoned.minute,
                label = label,
                isEnabled = true,
                repeatDaysBitmask = RepeatDays.NONE,
                durationMinutes = TEST_ALARM_DURATION_MINUTES,
            )

            val savedId = alarmRepository.saveAlarm(entity)
            testAlarmId.value = savedId

            val scheduledMillis = alarmScheduler.scheduleExactTrigger(
                alarmId = savedId,
                triggerAtMillis = triggerInstant.toEpochMilli(),
            )

            if (scheduledMillis != null) {
                val formattedTrigger = Instant.ofEpochMilli(scheduledMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(TIME_WITH_SECONDS_FORMATTER)
                localState.update { current ->
                    current.copy(
                        exactAlarmsGranted = true,
                        scheduledTriggerTimeText = formattedTrigger,
                        statusMessage = "Alarma programada para las $formattedTrigger. Bloquea la pantalla para probar.",
                        isStatusError = false,
                    )
                }
            } else {
                localState.update { current ->
                    current.copy(
                        exactAlarmsGranted = false,
                        statusMessage = "No se pudo programar la alarma exacta.",
                        isStatusError = true,
                    )
                }
            }
        }
    }

    fun cancelTestAlarm() {
        val id = testAlarmId.value ?: return
        viewModelScope.launch {
            alarmRepository.setAlarmEnabled(id, enabled = false)
            localState.update { current ->
                current.copy(
                    scheduledTriggerTimeText = null,
                    statusMessage = "Alarma de prueba cancelada.",
                    isStatusError = false,
                )
            }
        }
    }

    private data class LocalState(
        val notificationsGranted: Boolean = true,
        val exactAlarmsGranted: Boolean = true,
        val fullScreenIntentGranted: Boolean = true,
        val scheduledTriggerTimeText: String? = null,
        val statusMessage: String? = null,
        val isStatusError: Boolean = false,
    )

    companion object {
        private const val TEST_ALARM_DELAY_SECONDS = 15L
        private const val TEST_ALARM_DURATION_MINUTES = 1
        private val TIME_WITH_SECONDS_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    }
}
