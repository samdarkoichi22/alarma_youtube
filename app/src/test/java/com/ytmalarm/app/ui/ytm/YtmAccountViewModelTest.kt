package com.ytmalarm.app.ui.ytm

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.core.security.SessionStore
import com.ytmalarm.app.core.security.SessionStoreException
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class YtmAccountViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedClock = Clock.fixed(Instant.parse("2026-06-01T07:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun onLoginCookiesCaptured_withInvalidCookie_reportsInvalidLogin() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val repo = FakeMusicSourceRepository(store)
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.onLoginCookiesCaptured("PREF=only-pref")
        advanceUntilIdle()

        assertEquals(AccountMessage.InvalidLogin, viewModel.uiState.value.message)
        assertNull(store.load())
        job.cancel()
    }

    @Test
    fun onLoginCookiesCaptured_savesSessionAndSyncsPlaylists() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val repo = FakeMusicSourceRepository(store).apply {
            syncResult = listOf(
                CachedPlaylistEntity("PL1", "Mañanas", 10, null, fixedClock.millis()),
            )
        }
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.onLoginCookiesCaptured("SID=1; SAPISID=valid-token")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.connection is YtmConnection.Connected)
        assertFalse((state.connection as YtmConnection.Connected).sessionExpired)
        assertEquals(1, state.cachedPlaylistCount)
        assertEquals(AccountMessage.SyncSucceeded(1), state.message)
        assertEquals(fixedClock.millis(), store.load()?.savedAtEpochMs)
        job.cancel()
    }

    @Test
    fun onLoginCookiesCaptured_whenStoreFails_reportsStorageFailed() = runTest(testDispatcher) {
        val store = FakeSessionStore(failOnSave = true)
        val repo = FakeMusicSourceRepository(store)
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.onLoginCookiesCaptured("SAPISID=valid-token")
        advanceUntilIdle()

        assertEquals(AccountMessage.StorageFailed, viewModel.uiState.value.message)
        job.cancel()
    }

    @Test
    fun syncNow_onSessionExpired_marksConnectionExpired() = runTest(testDispatcher) {
        val store = FakeSessionStore(initial = YtmSession(cookie = "SAPISID=old"))
        val repo = FakeMusicSourceRepository(store).apply {
            syncError = MusicSourceError.SessionExpired()
        }
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.syncNow()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue((state.connection as YtmConnection.Connected).sessionExpired)
        assertTrue((state.message as AccountMessage.Failed).error is MusicSourceError.SessionExpired)
        job.cancel()
    }

    @Test
    fun previewPlaylist_loadsTracksAndCanBeDismissed() = runTest(testDispatcher) {
        val store = FakeSessionStore(initial = YtmSession(cookie = "SAPISID=ok"))
        val track = MusicTrack("dQw4w9WgXcQ", "Song", "Artist", null)
        val repo = FakeMusicSourceRepository(store).apply {
            tracksResult = listOf(track)
        }
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.previewPlaylist(CachedPlaylistEntity("PL1", "Morning", 1, null, 0L))
        advanceUntilIdle()

        val preview = viewModel.uiState.value.preview as PlaylistPreview.Loaded
        assertEquals("Morning", preview.playlistTitle)
        assertEquals(listOf(track), preview.tracks)

        viewModel.dismissPreview()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.preview)
        job.cancel()
    }

    @Test
    fun signOut_disconnectsAndClearsCachedPlaylists() = runTest(testDispatcher) {
        val store = FakeSessionStore(initial = YtmSession(cookie = "SAPISID=ok"))
        val repo = FakeMusicSourceRepository(store).apply {
            cached.value = listOf(CachedPlaylistEntity("PL1", "Morning", 5, null, 1L))
        }
        val viewModel = YtmAccountViewModel(store, repo, fixedClock)
        val job = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.signOut()
        advanceUntilIdle()

        assertEquals(YtmConnection.Disconnected, viewModel.uiState.value.connection)
        assertEquals(0, viewModel.uiState.value.cachedPlaylistCount)
        job.cancel()
    }

    private class FakeSessionStore(
        initial: YtmSession? = null,
        private val failOnSave: Boolean = false,
    ) : SessionStore {
        private val state = MutableStateFlow(initial)

        override fun observe(): Flow<YtmSession?> = state.asStateFlow()

        override suspend fun load(): YtmSession? = state.value

        override suspend fun save(session: YtmSession) {
            if (failOnSave) throw SessionStoreException("keystore error")
            state.value = session
        }

        override suspend fun updateProfile(profile: AccountProfile?) {
            state.value = state.value?.copy(profile = profile)
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private class FakeMusicSourceRepository(
        private val sessionStore: FakeSessionStore,
    ) : MusicSourceRepository {
        val cached = MutableStateFlow<List<CachedPlaylistEntity>>(emptyList())
        var syncResult: List<CachedPlaylistEntity> = emptyList()
        var syncError: MusicSourceError? = null
        var tracksResult: List<MusicTrack> = emptyList()

        override fun observeCachedPlaylists(): Flow<List<CachedPlaylistEntity>> = cached.asStateFlow()

        override suspend fun syncUserPlaylists(): List<CachedPlaylistEntity> {
            syncError?.let { throw it }
            cached.value = syncResult
            return syncResult
        }

        override suspend fun refreshAccountProfile(): AccountProfile = AccountProfile("Samuel")

        override suspend fun getPlaylistTracks(playlistId: String, maxTracks: Int): List<MusicTrack> = tracksResult

        override suspend fun resolveAudioStream(videoId: String): AudioStream =
            throw MusicSourceError.ExtractionFailed()

        override suspend fun signOut() {
            sessionStore.clear()
            cached.value = emptyList()
        }
    }
}
