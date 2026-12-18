package com.ytmalarm.app.ui.alarms

import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.YtmSession
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.NextTriggerCalculator
import com.ytmalarm.app.service.AlarmPlaybackStateHolder
import com.ytmalarm.app.ui.settings.AlarmPermissionsChecker
import com.ytmalarm.app.ui.settings.AlarmPermissionsStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-18T06:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_computesEarliestEnabledTriggerAndYtmConnection() = runTest(testDispatcher) {
        val repo = FakeAlarmRepository(
            listOf(
                AlarmEntity(id = 1L, hour = 8, minute = 0, isEnabled = true),
                AlarmEntity(id = 2L, hour = 6, minute = 30, isEnabled = true),
                AlarmEntity(id = 3L, hour = 6, minute = 15, isEnabled = false),
            ),
        )
        val sessionStore = FakeSessionStore(YtmSession(cookie = "SAPISID=ok"))
        val checker = FakePermissionsChecker(AlarmPermissionsStatus(batteryOptimizationIgnored = false))
        val viewModel = AlarmsViewModel(
            alarmRepository = repo,
            sessionStore = sessionStore,
            nextTriggerCalculator = NextTriggerCalculator(fixedClock),
            alarmPlaybackStateHolder = AlarmPlaybackStateHolder(),
            permissionsChecker = checker,
            clock = fixedClock,
        )

        val job = backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(3, state.alarms.size)
        assertTrue(state.isYtmConnected)
        assertFalse(state.permissionsStatus.allGranted)
        val expectedNext = NextTriggerCalculator(fixedClock)
            .calculateNextTriggerEpochMillis(hour = 6, minute = 30, repeatDaysBitmask = 0)
        assertEquals(expectedNext, state.nextTriggerEpochMillis)

        job.cancel()
    }

    @Test
    fun deleteAndUndo_reInsertsAlarmWithNewRowId() = runTest(testDispatcher) {
        val initial = AlarmEntity(id = 42L, hour = 7, minute = 15, label = "Gym", isEnabled = true)
        val repo = FakeAlarmRepository(listOf(initial))
        val viewModel = AlarmsViewModel(
            alarmRepository = repo,
            sessionStore = FakeSessionStore(null),
            nextTriggerCalculator = NextTriggerCalculator(fixedClock),
            alarmPlaybackStateHolder = AlarmPlaybackStateHolder(),
            permissionsChecker = FakePermissionsChecker(AlarmPermissionsStatus()),
            clock = fixedClock,
        )

        val job = backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()

        viewModel.deleteAlarm(initial)
        runCurrent()
        assertTrue(viewModel.uiState.value.alarms.isEmpty())
        assertNull(viewModel.uiState.value.nextTriggerEpochMillis)

        viewModel.undoDelete()
        runCurrent()
        val restored = viewModel.uiState.value.alarms
        assertEquals(1, restored.size)
        assertEquals("Gym", restored.first().label)
        assertEquals(7, restored.first().hour)
        assertEquals(15, restored.first().minute)

        job.cancel()
    }

    @Test
    fun refreshPermissions_updatesStatus() = runTest(testDispatcher) {
        val checker = FakePermissionsChecker(AlarmPermissionsStatus(exactAlarmsGranted = false))
        val viewModel = AlarmsViewModel(
            alarmRepository = FakeAlarmRepository(emptyList()),
            sessionStore = FakeSessionStore(null),
            nextTriggerCalculator = NextTriggerCalculator(fixedClock),
            alarmPlaybackStateHolder = AlarmPlaybackStateHolder(),
            permissionsChecker = checker,
            clock = fixedClock,
        )
        val job = backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()
        assertFalse(viewModel.uiState.value.permissionsStatus.exactAlarmsGranted)

        checker.status = AlarmPermissionsStatus(exactAlarmsGranted = true)
        viewModel.refreshPermissions()
        runCurrent()
        assertTrue(viewModel.uiState.value.permissionsStatus.exactAlarmsGranted)

        job.cancel()
    }

    private class FakeAlarmRepository(initial: List<AlarmEntity>) : AlarmRepository {
        private val flow = MutableStateFlow(initial)
        private var nextId = 100L

        override fun observeAlarms(): Flow<List<AlarmEntity>> = flow

        override fun observeAlarm(alarmId: Long): Flow<AlarmEntity?> =
            flow.map { list -> list.firstOrNull { it.id == alarmId } }

        override suspend fun getAlarm(alarmId: Long): AlarmEntity? =
            flow.value.firstOrNull { it.id == alarmId }

        override suspend fun getEnabledAlarms(): List<AlarmEntity> =
            flow.value.filter { it.isEnabled }

        override suspend fun saveAlarm(alarm: AlarmEntity): Long {
            val saved = if (alarm.id == 0L) alarm.copy(id = nextId++) else alarm
            flow.value = flow.value.filterNot { it.id == saved.id } + saved
            return saved.id
        }

        override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) {
            flow.value = flow.value.map { if (it.id == alarmId) it.copy(isEnabled = enabled) else it }
        }

        override suspend fun deleteAlarm(alarmId: Long) {
            flow.value = flow.value.filterNot { it.id == alarmId }
        }

        override suspend fun rescheduleAllEnabledAlarms(): Int = getEnabledAlarms().size
    }

    private class FakeSessionStore(initial: YtmSession?) : SessionStore {
        private val flow = MutableStateFlow(initial)
        override fun observe(): Flow<YtmSession?> = flow
        override suspend fun load(): YtmSession? = flow.value
        override suspend fun save(session: YtmSession) { flow.value = session }
        override suspend fun updateProfile(profile: AccountProfile?) = Unit
        override suspend fun clear() { flow.value = null }
    }

    private class FakePermissionsChecker(var status: AlarmPermissionsStatus) : AlarmPermissionsChecker {
        override fun check(): AlarmPermissionsStatus = status
    }
}
