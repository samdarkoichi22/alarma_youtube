package com.ytmalarm.app.ui.ytm

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.YtmSession
import com.ytmalarm.app.data.ytm.AudioStream
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import com.ytmalarm.app.data.ytm.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistPickerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun refresh_whenOfflineWithCache_keepsCachedPlaylistsAndFlagsOfflineMode() = runTest(testDispatcher) {
        val cachedPlaylist = CachedPlaylistEntity("PL1", "Mañanas Chill", 20, null, 100L)
        val repo = FakePickerRepository(
            initialPlaylists = listOf(cachedPlaylist),
            syncError = MusicSourceError.NoNetwork(),
        )
        val viewModel = PlaylistPickerViewModel(repo, FakePickerSessionStore(YtmSession("SAPISID=ok")))
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(listOf(cachedPlaylist), state.playlists)
        assertFalse(state.isRefreshing)
        assertEquals(PickerRefreshError.NO_NETWORK, state.refreshError)
        assertTrue(state.isShowingOfflineCache)
        job.cancel()
    }

    @Test
    fun refresh_onSessionExpired_setsSessionExpiredAndDoesNotFlagOfflineCache() = runTest(testDispatcher) {
        val cachedPlaylist = CachedPlaylistEntity("PL1", "Mañanas Chill", 20, null, 100L)
        val repo = FakePickerRepository(
            initialPlaylists = listOf(cachedPlaylist),
            syncError = MusicSourceError.SessionExpired(),
        )
        val viewModel = PlaylistPickerViewModel(repo, FakePickerSessionStore(YtmSession("SAPISID=old")))
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(PickerRefreshError.SESSION_EXPIRED, state.refreshError)
        assertFalse(state.isShowingOfflineCache)
        job.cancel()
    }

    @Test
    fun refresh_onSuccess_clearsPreviousError() = runTest(testDispatcher) {
        val synced = listOf(CachedPlaylistEntity("PL2", "Gym", 15, null, 200L))
        val repo = FakePickerRepository(
            initialPlaylists = emptyList(),
            syncResult = synced,
        )
        val viewModel = PlaylistPickerViewModel(repo, FakePickerSessionStore(YtmSession("SAPISID=ok")))
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(synced, state.playlists)
        assertNull(state.refreshError)
        assertFalse(state.isShowingOfflineCache)
        job.cancel()
    }

    private class FakePickerSessionStore(initial: YtmSession?) : SessionStore {
        private val state = MutableStateFlow(initial)
        override fun observe(): Flow<YtmSession?> = state.asStateFlow()
        override suspend fun load(): YtmSession? = state.value
        override suspend fun save(session: YtmSession) { state.value = session }
        override suspend fun updateProfile(profile: AccountProfile?) = Unit
        override suspend fun clear() { state.value = null }
    }

    private class FakePickerRepository(
        initialPlaylists: List<CachedPlaylistEntity>,
        private val syncResult: List<CachedPlaylistEntity> = initialPlaylists,
        private val syncError: MusicSourceError? = null,
    ) : MusicSourceRepository {
        private val cached = MutableStateFlow(initialPlaylists)

        override fun observeCachedPlaylists(): Flow<List<CachedPlaylistEntity>> = cached.asStateFlow()

        override suspend fun syncUserPlaylists(): List<CachedPlaylistEntity> {
            syncError?.let { throw it }
            cached.value = syncResult
            return syncResult
        }

        override suspend fun refreshAccountProfile(): AccountProfile = AccountProfile("Samuel")

        override suspend fun getPlaylistTracks(playlistId: String, maxTracks: Int): List<MusicTrack> = emptyList()

        override suspend fun resolveAudioStream(videoId: String): AudioStream =
            throw MusicSourceError.ExtractionFailed()

        override suspend fun signOut() {
            cached.value = emptyList()
        }
    }
}
