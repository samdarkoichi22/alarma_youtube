package com.ytmalarm.app.service

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.core.network.NetworkMonitor
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.data.ytm.AudioStream
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import com.ytmalarm.app.data.ytm.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmAudioOrchestratorTest {

    private val track1 = MusicTrack(
        videoId = "track000001",
        title = "First Morning",
        artist = "Artist One",
        thumbnailUrl = "https://example.com/1.jpg",
    )
    private val track2 = MusicTrack(
        videoId = "track000002",
        title = "Second Sunrise",
        artist = "Artist Two",
        thumbnailUrl = "https://example.com/2.jpg",
    )
    private val track3 = MusicTrack(
        videoId = "track000003",
        title = "Third Coffee",
        artist = "Artist Three",
        thumbnailUrl = "https://example.com/3.jpg",
    )

    // --- Scenario 1: Red OK (streaming playlist, shuffle, track chaining & wrap-around) ---

    @Test
    fun onlineWithPlaylist_shufflesPlaysFirstTrackAndChainsSubsequentTracks() = runTest {
        val network = FakeNetworkMonitor(hasInternet = true)
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2, track3) },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        var shuffleCalls = 0
        val orchestrator = createOrchestrator(
            network = network,
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
            shuffler = TrackShuffler { tracks ->
                shuffleCalls++
                tracks.reversed()
            },
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_MORNING",
                    playlistTitle = "Mañanas Chill",
                    shufflePlaylist = true,
                ),
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()

        assertEquals(1, shuffleCalls)
        assertEquals(0, fallback.startCount)
        assertEquals(listOf(track3.videoId), streamPlayer.playedVideoIds)
        assertEquals(
            listOf(
                RingingPlaybackMode.LoadingPlaylist,
                RingingPlaybackMode.PlayingPlaylist(
                    trackTitle = track3.title,
                    trackArtist = track3.artist,
                    trackArtworkUrl = track3.thumbnailUrl,
                    canSkipNext = true,
                    isSwitchingTrack = false,
                ),
            ),
            modes,
        )

        // Track 3 finishes naturally -> automatically chains track 2.
        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()

        assertEquals(listOf(track3.videoId, track2.videoId), streamPlayer.playedVideoIds)
        assertEquals(track2.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)
        assertEquals(0, fallback.startCount)

        // Track 2 finishes -> track 1 -> wraps around to track 3.
        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()
        assertEquals(track1.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)

        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()
        assertEquals(track3.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)
        assertEquals(0, fallback.startCount)

        job.cancel()
        runCurrent()
        assertEquals(0, fallback.startCount)
    }

    @Test
    fun onlineWithPlaylist_whenShuffleDisabled_preservesPlaylistOrder() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2) },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        var shuffleCalls = 0
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
            shuffler = TrackShuffler { tracks ->
                shuffleCalls++
                tracks.reversed()
            },
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_ORDERED",
                    playlistTitle = "Ordered",
                    shufflePlaylist = false,
                ),
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()

        assertEquals(0, shuffleCalls)
        assertEquals(listOf(track1.videoId), streamPlayer.playedVideoIds)
        assertEquals(track1.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)

        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()
        assertEquals(listOf(track1.videoId, track2.videoId), streamPlayer.playedVideoIds)
        assertEquals(0, fallback.startCount)

        job.cancel()
    }

    // --- Scenario 2: Sin red (instant 0 ms fallback) ---

    @Test
    fun offlineWithPlaylist_triggersFallbackImmediatelyAtZeroMs() = runTest {
        val network = FakeNetworkMonitor(hasInternet = false)
        val repository = FakeMusicSourceRepository(
            tracksResult = { error("Repository must not be called when offline") },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = network,
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_MORNING",
                playlistTitle = "Mañanas Chill",
                shufflePlaylist = true,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(0, repository.getPlaylistTracksCalls)
        assertEquals(0, repository.resolveAudioStreamCalls)
        assertEquals(0, streamPlayer.playedVideoIds.size)
        assertEquals(1, streamPlayer.stopCount)
        assertEquals(1, fallback.startCount)
        assertEquals(
            listOf(RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK)),
            modes,
        )
    }

    // --- Scenario 3: Timeout > 8 segundos (Watchdog) ---

    @Test
    fun watchdogTimeoutDuringPlaylistFetch_exceeding8Seconds_triggersFallbackAtExact8000Ms() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = {
                delay(15_000L)
                listOf(track1)
            },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_SLOW",
                    playlistTitle = "Slow",
                    shufflePlaylist = true,
                ),
                onModeChanged = { modes.add(it) },
            )
        }

        // One millisecond before the 8-second deadline: still loading, no fallback yet.
        advanceTimeBy(AlarmAudioOrchestrator.WATCHDOG_TIMEOUT_MS - 1L)
        runCurrent()
        assertEquals(0, fallback.startCount)
        assertEquals(listOf(RingingPlaybackMode.LoadingPlaylist), modes)

        // At exact 8,000 ms: watchdog fires and triggers fallback immediately.
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(AlarmAudioOrchestrator.WATCHDOG_TIMEOUT_MS, testScheduler.currentTime)
        assertTrue(job.isCompleted)
        assertEquals(1, fallback.startCount)
        assertTrue(streamPlayer.stopCount >= 1)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.WATCHDOG_TIMEOUT),
            modes.last(),
        )
    }

    @Test
    fun watchdogTimeoutDuringExoPlayerBuffering_sharesSingle8SecondBudget() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = {
                delay(2_000L)
                listOf(track1)
            },
            streamResult = { videoId ->
                delay(1_000L)
                sampleStream(videoId)
            },
        )
        val streamPlayer = FakeAlarmStreamPlayer(
            onPlayUntilReady = {
                // Buffering takes 10 s, exceeding the remaining 5 s of the 8 s budget.
                delay(10_000L)
            },
        )
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_BUFFER_STALL",
                    playlistTitle = "Buffering",
                    shufflePlaylist = false,
                ),
                onModeChanged = { modes.add(it) },
            )
        }

        advanceTimeBy(7_999L)
        runCurrent()
        assertEquals(0, fallback.startCount)
        assertEquals(listOf(track1.videoId), streamPlayer.playedVideoIds)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(8_000L, testScheduler.currentTime)
        assertTrue(job.isCompleted)
        assertTrue(streamPlayer.wasCancelledDuringReady)
        assertTrue(streamPlayer.stopCount >= 1)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.WATCHDOG_TIMEOUT),
            modes.last(),
        )
    }

    // --- Scenario 4: Sesión expirada ---

    @Test
    fun expiredSessionOnPlaylistFetch_triggersFallbackImmediatelyWithoutWaiting8Seconds() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { throw MusicSourceError.SessionExpired() },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_MORNING",
                playlistTitle = "Mañanas Chill",
                shufflePlaylist = true,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(0, streamPlayer.playedVideoIds.size)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.SESSION_EXPIRED),
            modes.last(),
        )
    }

    @Test
    fun expiredSessionOnStreamResolve_triggersFallbackImmediatelyWithoutRetryingOtherTracks() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2, track3) },
            streamResult = { throw MusicSourceError.SessionExpired() },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_MORNING",
                playlistTitle = "Mañanas Chill",
                shufflePlaylist = false,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(1, repository.resolveAudioStreamCalls)
        assertEquals(0, streamPlayer.playedVideoIds.size)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.SESSION_EXPIRED),
            modes.last(),
        )
    }

    // --- Scenario 5: Playlist vacía ---

    @Test
    fun emptyPlaylistException_triggersFallbackImmediatelyWithoutWaiting8Seconds() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { throw MusicSourceError.EmptyPlaylist() },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_EMPTY",
                playlistTitle = "Empty",
                shufflePlaylist = true,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(0, repository.resolveAudioStreamCalls)
        assertEquals(0, streamPlayer.playedVideoIds.size)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.EMPTY_PLAYLIST),
            modes.last(),
        )
    }

    @Test
    fun emptyPlaylistListReturned_triggersFallbackImmediately() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { emptyList() },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_EMPTY_LIST",
                playlistTitle = "Empty",
                shufflePlaylist = false,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.EMPTY_PLAYLIST),
            modes.last(),
        )
    }

    // --- Additional reliability & user control scenarios ---

    @Test
    fun nullPlaylistId_startsSystemToneFallbackImmediatelyWithoutNetworkCheck() = runTest {
        var networkChecks = 0
        val network = object : NetworkMonitor {
            override fun hasValidatedInternet(): Boolean {
                networkChecks++
                return true
            }
        }
        val repository = FakeMusicSourceRepository(tracksResult = { listOf(track1) })
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = network,
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = null,
                playlistTitle = null,
                shufflePlaylist = true,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0L, testScheduler.currentTime)
        assertEquals(0, networkChecks)
        assertEquals(0, repository.getPlaylistTracksCalls)
        assertEquals(1, fallback.startCount)
        assertEquals(
            listOf(RingingPlaybackMode.Fallback(FallbackReason.SYSTEM_TONE_CONFIGURED)),
            modes,
        )
    }

    @Test
    fun manualSkipRequest_transitionsToNextTrackWithoutFallback() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2, track3) },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val skipChannel = Channel<Unit>(Channel.CONFLATED)
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_SKIP",
                    playlistTitle = "Skip Test",
                    shufflePlaylist = false,
                ),
                skipRequests = skipChannel,
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()
        assertEquals(track1.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)

        skipChannel.trySend(Unit)
        runCurrent()

        val playingModes = modes.filterIsInstance<RingingPlaybackMode.PlayingPlaylist>()
        assertTrue(playingModes.any { it.trackTitle == track1.title && it.isSwitchingTrack })
        assertEquals(track2.title, playingModes.last().trackTitle)
        assertFalse(playingModes.last().isSwitchingTrack)
        assertEquals(listOf(track1.videoId, track2.videoId), streamPlayer.playedVideoIds)
        assertEquals(0, fallback.startCount)

        job.cancel()
        skipChannel.close()
    }

    @Test
    fun midPlaylistNextTrackExtractionFailure_skipsBrokenTrackAndKeepsPlaying() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2, track3) },
            streamResult = { videoId ->
                if (videoId == track2.videoId) {
                    throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.UNAVAILABLE)
                }
                sampleStream(videoId)
            },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_PARTIAL_FAIL",
                    playlistTitle = "Partial Fail",
                    shufflePlaylist = false,
                ),
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()
        assertEquals(track1.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)

        // Track 1 ends -> track 2 fails extraction -> seamlessly jumps to track 3.
        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()

        assertEquals(listOf(track1.videoId, track3.videoId), streamPlayer.playedVideoIds)
        assertEquals(track3.title, (modes.last() as RingingPlaybackMode.PlayingPlaylist).trackTitle)
        assertEquals(0, fallback.startCount)

        job.cancel()
    }

    @Test
    fun midPlaylistAllRemainingTracksFail_fallsBackImmediatelyWithoutSilence() = runTest {
        var failResolving = false
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2) },
            streamResult = { videoId ->
                if (failResolving) {
                    throw MusicSourceError.ExtractionFailed(MusicSourceError.Reason.NO_PLAYABLE_STREAM)
                }
                sampleStream(videoId)
            },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_ALL_FAIL_LATER",
                    playlistTitle = "All Fail",
                    shufflePlaylist = false,
                ),
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()
        assertEquals(0, fallback.startCount)

        failResolving = true
        streamPlayer.completeCurrentTrack(StreamCompletion.Ended)
        runCurrent()

        assertTrue(job.isCompleted)
        assertEquals(1, fallback.startCount)
        assertTrue(streamPlayer.stopCount >= 1)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.PLAYBACK_ERROR),
            modes.last(),
        )
    }

    @Test
    fun midPlaybackPlayerErrorAfterNetworkLoss_fallsBackImmediatelyWithNoNetwork() = runTest {
        val network = FakeNetworkMonitor(hasInternet = true)
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2) },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = network,
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )
        val modes = mutableListOf<RingingPlaybackMode>()

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_DROP",
                    playlistTitle = "Drop",
                    shufflePlaylist = false,
                ),
                onModeChanged = { modes.add(it) },
            )
        }
        runCurrent()
        assertEquals(0, fallback.startCount)

        network.hasInternet = false
        streamPlayer.completeCurrentTrack(StreamCompletion.Failed("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"))
        runCurrent()

        assertTrue(job.isCompleted)
        assertEquals(1, fallback.startCount)
        assertEquals(
            RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK),
            modes.last(),
        )
    }

    @Test
    fun callerCancellationDuringWatchdog_doesNotTriggerFallback() = runTest {
        val repository = FakeMusicSourceRepository(
            tracksResult = {
                delay(15_000L)
                listOf(track1)
            },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = FakeNetworkMonitor(hasInternet = true),
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_CANCELLED",
                    playlistTitle = "Cancelled",
                    shufflePlaylist = true,
                ),
                onModeChanged = {},
            )
        }

        advanceTimeBy(3_000L)
        runCurrent()
        job.cancel()
        advanceTimeBy(10_000L)
        runCurrent()

        assertEquals(0, fallback.startCount)
    }

    @Test
    fun setVolumeDuringFadeOut_appliesToActivePlayerAndPreservesAcrossLateFallback() = runTest {
        val network = FakeNetworkMonitor(hasInternet = true)
        val repository = FakeMusicSourceRepository(
            tracksResult = { listOf(track1, track2) },
        )
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(
            network = network,
            repository = repository,
            streamPlayer = streamPlayer,
            fallback = fallback,
        )

        val job = launch {
            orchestrator.runPlayback(
                request = AlarmPlaybackRequest(
                    playlistId = "PL_FADE",
                    playlistTitle = "Fade",
                    shufflePlaylist = false,
                ),
                onModeChanged = {},
            )
        }
        runCurrent()

        orchestrator.setVolume(0.35f)
        assertEquals(0.35f, streamPlayer.lastVolume, 0.001f)
        assertEquals(0.35f, fallback.lastVolume, 0.001f)

        // Simulate network drop and fallback while fade-out is already at 0.35f.
        network.hasInternet = false
        streamPlayer.completeCurrentTrack(StreamCompletion.Failed("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"))
        runCurrent()

        assertTrue(job.isCompleted)
        assertEquals(1, fallback.startCount)
        assertEquals(0.35f, fallback.lastVolume, 0.001f)
    }

    @Test
    fun forceOfflineFallback_ignoresInternetAndPlaylistAndStartsFallbackImmediately() = runTest {
        val network = FakeNetworkMonitor(hasInternet = true)
        val repository = FakeMusicSourceRepository(tracksResult = { listOf(track1) })
        val streamPlayer = FakeAlarmStreamPlayer()
        val fallback = FakeFallbackAudioController()
        val orchestrator = createOrchestrator(network, repository, streamPlayer, fallback)
        val modes = mutableListOf<RingingPlaybackMode>()

        orchestrator.runPlayback(
            request = AlarmPlaybackRequest(
                playlistId = "PL_MORNING",
                playlistTitle = "Mañanas Chill",
                shufflePlaylist = true,
                forceOfflineFallback = true,
            ),
            onModeChanged = { modes.add(it) },
        )

        assertEquals(0, repository.getPlaylistTracksCalls)
        assertEquals(1, fallback.startCount)
        assertEquals(listOf(RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK)), modes)
    }

    private fun TestScope.createOrchestrator(
        network: NetworkMonitor,
        repository: MusicSourceRepository,
        streamPlayer: AlarmStreamPlayer,
        fallback: FallbackAudioController,
        shuffler: TrackShuffler = TrackShuffler { it },
    ): AlarmAudioOrchestrator = AlarmAudioOrchestrator(
        networkMonitor = network,
        musicSourceRepository = repository,
        streamPlayer = streamPlayer,
        fallbackAudioController = fallback,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        trackShuffler = shuffler,
    )

    private fun sampleStream(videoId: String): AudioStream = AudioStream(
        videoId = videoId,
        url = "https://example.invalid/audio/$videoId",
        headers = mapOf("User-Agent" to "YTMAlarmTest"),
        expiresAtEpochMs = null,
        mimeType = "audio/webm",
        codecs = "opus",
        bitrate = 128_000,
        loudnessDb = -4.0,
    )

    private class FakeNetworkMonitor(var hasInternet: Boolean) : NetworkMonitor {
        override fun hasValidatedInternet(): Boolean = hasInternet
    }

    private class FakeMusicSourceRepository(
        private val tracksResult: suspend (String) -> List<MusicTrack>,
        private val streamResult: suspend (String) -> AudioStream = { videoId ->
            AudioStream(
                videoId = videoId,
                url = "https://example.invalid/audio/$videoId",
                headers = emptyMap(),
                expiresAtEpochMs = null,
                mimeType = "audio/webm",
                codecs = "opus",
                bitrate = 128_000,
                loudnessDb = null,
            )
        },
    ) : MusicSourceRepository {
        var getPlaylistTracksCalls: Int = 0
        var resolveAudioStreamCalls: Int = 0

        override fun observeCachedPlaylists(): Flow<List<CachedPlaylistEntity>> = emptyFlow()

        override suspend fun syncUserPlaylists(): List<CachedPlaylistEntity> = emptyList()

        override suspend fun refreshAccountProfile(): AccountProfile = AccountProfile("Test")

        override suspend fun getPlaylistTracks(playlistId: String, maxTracks: Int): List<MusicTrack> {
            getPlaylistTracksCalls++
            return tracksResult(playlistId)
        }

        override suspend fun resolveAudioStream(videoId: String): AudioStream {
            resolveAudioStreamCalls++
            return streamResult(videoId)
        }

        override suspend fun signOut() = Unit
    }

    private class FakeAlarmStreamPlayer(
        private val onPlayUntilReady: suspend (AudioStream) -> Unit = {},
    ) : AlarmStreamPlayer {
        val playedVideoIds = mutableListOf<String>()
        var stopCount: Int = 0
        var releaseCount: Int = 0
        var lastVolume: Float = 1f
        var wasCancelledDuringReady: Boolean = false

        private var activeTrackCompletion: CompletableDeferred<StreamCompletion>? = null

        override suspend fun playUntilReady(stream: AudioStream) {
            playedVideoIds.add(stream.videoId)
            try {
                onPlayUntilReady(stream)
            } catch (error: CancellationException) {
                wasCancelledDuringReady = true
                throw error
            }
            activeTrackCompletion = CompletableDeferred()
        }

        override suspend fun awaitTrackCompletion(): StreamCompletion {
            return (activeTrackCompletion ?: CompletableDeferred()).await()
        }

        fun completeCurrentTrack(completion: StreamCompletion) {
            activeTrackCompletion?.complete(completion)
        }

        override fun setVolume(volume: Float) {
            lastVolume = volume
        }

        override fun stop() {
            stopCount++
        }

        override fun release() {
            releaseCount++
        }
    }

    private class FakeFallbackAudioController : FallbackAudioController {
        var startCount: Int = 0
        var stopCount: Int = 0
        var lastVolume: Float = 1f
        private var playing: Boolean = false

        override val isPlaying: Boolean
            get() = playing

        override fun start(): Boolean {
            startCount++
            playing = true
            lastVolume = 1f
            return true
        }

        override fun setVolume(volume: Float) {
            lastVolume = volume
        }

        override fun stop() {
            stopCount++
            playing = false
        }
    }
}
