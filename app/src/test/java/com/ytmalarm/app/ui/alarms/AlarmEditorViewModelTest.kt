package com.ytmalarm.app.ui.alarms

import androidx.lifecycle.SavedStateHandle
import com.ytmalarm.app.core.database.dao.PlaylistDao
import com.ytmalarm.app.core.database.entity.AlarmEntity
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.data.alarm.NextTriggerCalculator
import com.ytmalarm.app.data.alarm.RepeatDays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmEditorViewModelTest {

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
    fun newAlarm_defaultsToFiveMinutesAndSavesCorrectly() = runTest(testDispatcher) {
        val repo = FakeAlarmRepository(emptyList())
        val viewModel = AlarmEditorViewModel(
            savedStateHandle = SavedStateHandle(),
            alarmRepository = repo,
            playlistDao = FakePlaylistDao(emptyList()),
            nextTriggerCalculator = NextTriggerCalculator(fixedClock),
            clock = fixedClock,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isLoaded)
        assertFalse(viewModel.uiState.value.isEditMode)
        assertEquals(AlarmEntity.DEFAULT_DURATION_MINUTES, viewModel.uiState.value.durationMinutes)

        viewModel.onTimeChanged(hour = 7, minute = 45)
        viewModel.onSelectRepeatMode()
        viewModel.onToggleDay(DayOfWeek.SATURDAY)
        viewModel.onCustomDurationChanged(25)
        viewModel.onPlaylistSelected(CachedPlaylistEntity("PL1", "Mañanas Chill", 40, null, 0L))
        viewModel.onShuffleChanged(false)
        viewModel.onLabelChanged("Universidad")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        val saved = repo.savedAlarms.single()
        assertEquals(7, saved.hour)
        assertEquals(45, saved.minute)
        assertEquals(25, saved.durationMinutes)
        assertEquals("PL1", saved.playlistId)
        assertEquals("Mañanas Chill", saved.playlistTitle)
        assertFalse(saved.shufflePlaylist)
        assertEquals("Universidad", saved.label)
        assertTrue(RepeatDays.contains(saved.repeatDaysBitmask, DayOfWeek.SATURDAY))
    }

    @Test
    fun editAlarm_loadsExistingAlarmAndSupportsSystemToneFallback() = runTest(testDispatcher) {
        val existing = AlarmEntity(
            id = 5L,
            hour = 9,
            minute = 15,
            label = "Gym",
            isEnabled = false,
            repeatDaysBitmask = RepeatDays.fromDays(DayOfWeek.MONDAY),
            durationMinutes = 12,
            playlistId = "PL_GYM",
            playlistTitle = "Gym",
            shufflePlaylist = true,
        )
        val repo = FakeAlarmRepository(listOf(existing))
        val playlistDao = FakePlaylistDao(
            listOf(CachedPlaylistEntity("PL_GYM", "Gym Energía", 22, "https://img", 0L)),
        )
        val viewModel = AlarmEditorViewModel(
            savedStateHandle = SavedStateHandle(mapOf("alarmId" to 5L)),
            alarmRepository = repo,
            playlistDao = playlistDao,
            nextTriggerCalculator = NextTriggerCalculator(fixedClock),
            clock = fixedClock,
        )
        advanceUntilIdle()

        val loaded = viewModel.uiState.value
        assertTrue(loaded.isEditMode)
        assertTrue(loaded.isCustomDuration)
        assertEquals(12, loaded.durationMinutes)
        assertEquals("Gym Energía", loaded.playlistTitle)
        assertEquals(22, loaded.playlistTrackCount)

        viewModel.onUseSystemTone()
        viewModel.onSelectOneShot()
        viewModel.save()
        advanceUntilIdle()

        val saved = repo.savedAlarms.last()
        assertEquals(5L, saved.id)
        assertNull(saved.playlistId)
        assertNull(saved.playlistTitle)
        assertEquals(RepeatDays.NONE, saved.repeatDaysBitmask)
        assertTrue(saved.isEnabled)
    }

    private class FakeAlarmRepository(initial: List<AlarmEntity>) : AlarmRepository {
        private val flow = MutableStateFlow(initial)
        val savedAlarms = mutableListOf<AlarmEntity>()

        override fun observeAlarms(): Flow<List<AlarmEntity>> = flow
        override fun observeAlarm(alarmId: Long): Flow<AlarmEntity?> =
            flow.map { list -> list.firstOrNull { it.id == alarmId } }
        override suspend fun getAlarm(alarmId: Long): AlarmEntity? =
            flow.value.firstOrNull { it.id == alarmId }
        override suspend fun getEnabledAlarms(): List<AlarmEntity> =
            flow.value.filter { it.isEnabled }
        override suspend fun saveAlarm(alarm: AlarmEntity): Long {
            val saved = if (alarm.id == 0L) alarm.copy(id = 1L) else alarm
            savedAlarms.add(saved)
            return saved.id
        }
        override suspend fun setAlarmEnabled(alarmId: Long, enabled: Boolean) = Unit
        override suspend fun deleteAlarm(alarmId: Long) = Unit
        override suspend fun rescheduleAllEnabledAlarms(): Int = 0
    }

    private class FakePlaylistDao(private val playlists: List<CachedPlaylistEntity>) : PlaylistDao {
        override fun observeAll(): Flow<List<CachedPlaylistEntity>> = emptyFlow()
        override suspend fun getAll(): List<CachedPlaylistEntity> = playlists
        override suspend fun getById(playlistId: String): CachedPlaylistEntity? =
            playlists.firstOrNull { it.playlistId == playlistId }
        override suspend fun upsertAll(playlists: List<CachedPlaylistEntity>) = Unit
        override suspend fun clearAll() = Unit
    }
}
