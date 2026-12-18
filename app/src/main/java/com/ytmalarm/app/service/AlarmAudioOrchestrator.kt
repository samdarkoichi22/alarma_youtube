package com.ytmalarm.app.service

import com.ytmalarm.app.core.network.NetworkMonitor
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import com.ytmalarm.app.data.ytm.MusicTrack
import com.ytmalarm.app.service.di.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Shuffles playlist tracks when `shufflePlaylist == true`; injectable for deterministic tests. */
fun interface TrackShuffler {
    fun shuffle(tracks: List<MusicTrack>): List<MusicTrack>
}

/** Input parameters describing what audio source an active alarm session should play. */
data class AlarmPlaybackRequest(
    val playlistId: String?,
    val playlistTitle: String?,
    val shufflePlaylist: Boolean,
    val forceOfflineFallback: Boolean = false,
)

/**
 * Coordinates in-app playlist streaming and the strict 8-second Watchdog fallback state machine:
 *
 * 1. If `playlistId` is null/blank -> immediately triggers [FallbackAudioController] (0 s).
 * 2. If [NetworkMonitor.hasValidatedInternet] is `false` -> immediately triggers
 *    [FallbackAudioController] (0 s, without contacting YouTube Music).
 * 3. Otherwise runs a strict [WATCHDOG_TIMEOUT_MS] (8 s) timeout to fetch playlist tracks
 *    (shuffling if `shufflePlaylist == true`), resolve the first playable stream, and bring
 *    [AlarmStreamPlayer] to `STATE_READY`.
 * 4. On any error (expired session, empty playlist, extraction/player error) or timeout ->
 *    stops streaming and switches immediately to [FallbackAudioController] with zero silence.
 * 5. While playing a playlist, chains each subsequent track automatically (and supports manual
 *    skip-next commands via [skipRequests]). If a subsequent track fails, tries remaining tracks
 *    or falls back immediately without ever leaving the alarm silent.
 *
 * Exposes a suspending API without retaining a `CoroutineScope`; cancellation is owned by
 * [AlarmPlaybackService].
 */
class AlarmAudioOrchestrator @Inject constructor(
    private val networkMonitor: NetworkMonitor,
    private val musicSourceRepository: MusicSourceRepository,
    private val streamPlayer: AlarmStreamPlayer,
    private val fallbackAudioController: FallbackAudioController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val trackShuffler: TrackShuffler,
) {

    @Volatile
    private var currentVolume: Float = 1f

    suspend fun runPlayback(
        request: AlarmPlaybackRequest,
        skipRequests: ReceiveChannel<Unit>? = null,
        onModeChanged: (RingingPlaybackMode) -> Unit,
    ) {
        currentVolume = 1f
        streamPlayer.setVolume(1f)

        if (request.forceOfflineFallback) {
            activateFallback(FallbackReason.NO_NETWORK, onModeChanged)
            return
        }

        val playlistId = request.playlistId?.takeIf { it.isNotBlank() }
        if (playlistId == null) {
            activateFallback(FallbackReason.SYSTEM_TONE_CONFIGURED, onModeChanged)
            return
        }

        if (!networkMonitor.hasValidatedInternet()) {
            activateFallback(FallbackReason.NO_NETWORK, onModeChanged)
            return
        }

        onModeChanged(RingingPlaybackMode.LoadingPlaylist)

        val startup = withTimeoutOrNull(WATCHDOG_TIMEOUT_MS) {
            try {
                startInitialPlaylistTrack(
                    playlistId = playlistId,
                    shufflePlaylist = request.shufflePlaylist,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: MusicSourceError.SessionExpired) {
                StartupOutcome.Failed(FallbackReason.SESSION_EXPIRED)
            } catch (_: MusicSourceError.NoNetwork) {
                StartupOutcome.Failed(FallbackReason.NO_NETWORK)
            } catch (_: MusicSourceError.EmptyPlaylist) {
                StartupOutcome.Failed(FallbackReason.EMPTY_PLAYLIST)
            } catch (_: Exception) {
                StartupOutcome.Failed(FallbackReason.PLAYBACK_ERROR)
            }
        }

        val ready = when (startup) {
            is StartupOutcome.Ready -> startup
            is StartupOutcome.Failed -> {
                activateFallback(startup.reason, onModeChanged)
                return
            }
            null -> {
                activateFallback(FallbackReason.WATCHDOG_TIMEOUT, onModeChanged)
                return
            }
        }

        val queue = ready.queue
        var currentIndex = ready.currentIndex
        val canSkip = queue.size > 1

        while (true) {
            val currentTrack = queue[currentIndex]
            onModeChanged(
                RingingPlaybackMode.PlayingPlaylist(
                    trackTitle = currentTrack.title,
                    trackArtist = currentTrack.artist,
                    trackArtworkUrl = currentTrack.thumbnailUrl,
                    canSkipNext = canSkip,
                    isSwitchingTrack = false,
                ),
            )

            drainPendingSkips(skipRequests)

            val waitResult = awaitTrackEndOrSkip(
                skipRequests = skipRequests,
                canSkip = canSkip,
            )

            if (waitResult == TrackWaitResult.SKIP_REQUESTED) {
                onModeChanged(
                    RingingPlaybackMode.PlayingPlaylist(
                        trackTitle = currentTrack.title,
                        trackArtist = currentTrack.artist,
                        trackArtworkUrl = currentTrack.thumbnailUrl,
                        canSkipNext = canSkip,
                        isSwitchingTrack = true,
                    ),
                )
            }

            if (!networkMonitor.hasValidatedInternet()) {
                activateFallback(FallbackReason.NO_NETWORK, onModeChanged)
                return
            }

            val nextStartIndex = (currentIndex + 1) % queue.size
            val transition = withTimeoutOrNull(WATCHDOG_TIMEOUT_MS) {
                resolveAndPlayFromQueue(
                    queue = queue,
                    startIndex = nextStartIndex,
                )
            }

            when (transition) {
                is TrackStartAttempt.Started -> {
                    currentIndex = transition.trackIndex
                }
                is TrackStartAttempt.Failed -> {
                    activateFallback(transition.reason, onModeChanged)
                    return
                }
                null -> {
                    activateFallback(FallbackReason.WATCHDOG_TIMEOUT, onModeChanged)
                    return
                }
            }
        }
    }

    /** Applies volume `[0f, 1f]` (e.g. during the 2-second fade-out) to both audio outputs. */
    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        currentVolume = clamped
        streamPlayer.setVolume(clamped)
        fallbackAudioController.setVolume(clamped)
    }

    /** Immediately silences any active streaming or fallback audio. Safe to call repeatedly. */
    fun stop() {
        streamPlayer.stop()
        fallbackAudioController.stop()
    }

    /** Stops audio and releases the underlying ExoPlayer instance (called in `Service.onDestroy`). */
    fun release() {
        streamPlayer.release()
        fallbackAudioController.stop()
    }

    private suspend fun startInitialPlaylistTrack(
        playlistId: String,
        shufflePlaylist: Boolean,
    ): StartupOutcome {
        val fetchedTracks = musicSourceRepository.getPlaylistTracks(playlistId)
        if (fetchedTracks.isEmpty()) {
            throw MusicSourceError.EmptyPlaylist()
        }

        val queue = if (shufflePlaylist) {
            trackShuffler.shuffle(fetchedTracks)
        } else {
            fetchedTracks
        }
        if (queue.isEmpty()) {
            throw MusicSourceError.EmptyPlaylist()
        }

        return when (val attempt = resolveAndPlayFromQueue(queue = queue, startIndex = 0)) {
            is TrackStartAttempt.Started -> StartupOutcome.Ready(
                queue = queue,
                currentIndex = attempt.trackIndex,
            )
            is TrackStartAttempt.Failed -> StartupOutcome.Failed(attempt.reason)
        }
    }

    private suspend fun resolveAndPlayFromQueue(
        queue: List<MusicTrack>,
        startIndex: Int,
    ): TrackStartAttempt {
        val maxAttempts = minOf(queue.size, MAX_TRACK_ATTEMPTS_PER_TRANSITION)
        var lastFailureReason = FallbackReason.PLAYBACK_ERROR

        for (offset in 0 until maxAttempts) {
            val candidateIndex = (startIndex + offset) % queue.size
            val candidate = queue[candidateIndex]

            if (!networkMonitor.hasValidatedInternet()) {
                return TrackStartAttempt.Failed(FallbackReason.NO_NETWORK)
            }

            try {
                val stream = musicSourceRepository.resolveAudioStream(candidate.videoId)
                streamPlayer.setVolume(currentVolume)
                streamPlayer.playUntilReady(stream)
                return TrackStartAttempt.Started(trackIndex = candidateIndex)
            } catch (error: CancellationException) {
                throw error
            } catch (_: MusicSourceError.SessionExpired) {
                return TrackStartAttempt.Failed(FallbackReason.SESSION_EXPIRED)
            } catch (_: MusicSourceError.NoNetwork) {
                return TrackStartAttempt.Failed(FallbackReason.NO_NETWORK)
            } catch (_: Exception) {
                lastFailureReason = FallbackReason.PLAYBACK_ERROR
            }
        }

        return TrackStartAttempt.Failed(lastFailureReason)
    }

    private suspend fun awaitTrackEndOrSkip(
        skipRequests: ReceiveChannel<Unit>?,
        canSkip: Boolean,
    ): TrackWaitResult = coroutineScope {
        val completionDeferred = async { streamPlayer.awaitTrackCompletion() }
        try {
            if (!canSkip || skipRequests == null) {
                return@coroutineScope completionDeferred.await().toWaitResult()
            }
            select {
                completionDeferred.onAwait { completion ->
                    completion.toWaitResult()
                }
                skipRequests.onReceiveCatching { result ->
                    if (result.isSuccess) {
                        TrackWaitResult.SKIP_REQUESTED
                    } else {
                        completionDeferred.await().toWaitResult()
                    }
                }
            }
        } finally {
            completionDeferred.cancel()
        }
    }

    private fun drainPendingSkips(skipRequests: ReceiveChannel<Unit>?) {
        if (skipRequests == null) return
        while (skipRequests.tryReceive().isSuccess) {
            // Discard duplicate skip presses queued while already switching tracks.
        }
    }

    private suspend fun activateFallback(
        reason: FallbackReason,
        onModeChanged: (RingingPlaybackMode) -> Unit,
    ) {
        streamPlayer.stop()
        try {
            withContext(ioDispatcher) {
                fallbackAudioController.start()
            }
        } catch (error: CancellationException) {
            fallbackAudioController.stop()
            throw error
        }
        fallbackAudioController.setVolume(currentVolume)
        onModeChanged(RingingPlaybackMode.Fallback(reason))
    }

    private fun StreamCompletion.toWaitResult(): TrackWaitResult = when (this) {
        StreamCompletion.Ended -> TrackWaitResult.ENDED
        is StreamCompletion.Failed -> TrackWaitResult.FAILED
    }

    private sealed interface StartupOutcome {
        data class Ready(val queue: List<MusicTrack>, val currentIndex: Int) : StartupOutcome
        data class Failed(val reason: FallbackReason) : StartupOutcome
    }

    private sealed interface TrackStartAttempt {
        data class Started(val trackIndex: Int) : TrackStartAttempt
        data class Failed(val reason: FallbackReason) : TrackStartAttempt
    }

    private enum class TrackWaitResult {
        ENDED,
        FAILED,
        SKIP_REQUESTED,
    }

    companion object {
        const val WATCHDOG_TIMEOUT_MS = 8_000L
        private const val MAX_TRACK_ATTEMPTS_PER_TRANSITION = 5
    }
}
