package com.ytmalarm.app.service

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.ytmalarm.app.data.ytm.AudioStream
import com.ytmalarm.app.service.di.MainDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import android.media.AudioAttributes as PlatformAudioAttributes
import androidx.media3.common.AudioAttributes as Media3AudioAttributes

/** Outcome of an active stream track after it has reached `Player.STATE_READY`. */
sealed interface StreamCompletion {
    data object Ended : StreamCompletion
    data class Failed(val errorCode: String) : StreamCompletion
}

/**
 * Sanitized playback failure from [AlarmStreamPlayer].
 * Never retains raw ExoPlayer exception messages or causes because HTTP data source errors
 * may embed signed stream URLs.
 */
class StreamPlaybackException(
    val errorCode: String,
) : Exception("Alarm stream playback failed ($errorCode)")

/**
 * Abstraction over in-app audio stream playback (backed by Media3 ExoPlayer in production)
 * so [AlarmAudioOrchestrator] can be tested deterministically with `TestDispatcher`.
 */
interface AlarmStreamPlayer {

    /**
     * Prepares and begins playing [stream], suspending until the player reaches `STATE_READY`.
     * Throws [StreamPlaybackException] if playback fails before becoming ready.
     * Cancelling this coroutine stops playback cleanly.
     */
    suspend fun playUntilReady(stream: AudioStream)

    /**
     * Suspends until the track started by [playUntilReady] either finishes naturally
     * ([StreamCompletion.Ended]) or hits a runtime playback error ([StreamCompletion.Failed]).
     */
    suspend fun awaitTrackCompletion(): StreamCompletion

    /** Sets playback volume linearly in `[0f, 1f]` and preserves it across track switches. */
    fun setVolume(volume: Float)

    /** Stops playback immediately and clears loaded media items. Safe to call repeatedly. */
    fun stop()

    /** Stops playback and releases the underlying player instance. */
    fun release()
}

/**
 * Media3 [ExoPlayer] implementation configured strictly for alarm playback:
 * - [C.USAGE_ALARM] + [C.AUDIO_CONTENT_TYPE_MUSIC] so alarms sound even at 0 media volume / DND.
 * - `handleAudioFocus = false` in ExoPlayer + explicit non-yielding transient alarm audio focus
 *   request so other apps pause while the alarm never yields to notifications.
 * - `setHandleAudioBecomingNoisy(false)` so disconnecting headphones never pauses the alarm.
 * - Never logs signed URLs or authentication headers.
 */
@OptIn(UnstableApi::class)
class ExoPlayerAlarmStreamPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioManager: AudioManager,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher,
) : AlarmStreamPlayer {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val media3AlarmAudioAttributes: Media3AudioAttributes by lazy {
        Media3AudioAttributes.Builder()
            .setUsage(C.USAGE_ALARM)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }

    private val platformAlarmAudioAttributes: PlatformAudioAttributes by lazy {
        PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_ALARM)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private var exoPlayer: ExoPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var currentVolume: Float = 1f

    private var currentTrackToken: Long = 0L
    private var awaitingReady: Boolean = false
    private var readyReached: Boolean = false
    private var readyContinuation: CancellableContinuation<Unit>? = null
    private var completionContinuation: CancellableContinuation<StreamCompletion>? = null
    private var pendingCompletion: StreamCompletion? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    if (awaitingReady && !readyReached) {
                        readyReached = true
                        awaitingReady = false
                        val cont = readyContinuation
                        readyContinuation = null
                        if (cont != null && cont.isActive) {
                            cont.resume(Unit)
                        }
                    }
                }
                Player.STATE_ENDED -> {
                    if (awaitingReady && !readyReached) {
                        awaitingReady = false
                        val cont = readyContinuation
                        readyContinuation = null
                        if (cont != null && cont.isActive) {
                            cont.resumeWithException(StreamPlaybackException(ERROR_ENDED_BEFORE_READY))
                        }
                    } else if (readyReached) {
                        deliverCompletion(StreamCompletion.Ended)
                    }
                }
                Player.STATE_IDLE -> {
                    if (awaitingReady && !readyReached) {
                        awaitingReady = false
                        val cont = readyContinuation
                        readyContinuation = null
                        if (cont != null && cont.isActive) {
                            cont.resumeWithException(StreamPlaybackException(ERROR_IDLE_BEFORE_READY))
                        }
                    }
                }
                Player.STATE_BUFFERING -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Log only Media3's symbolic error code; never log the exception message or cause
            // because HttpDataSourceException may include signed stream URLs.
            val errorCodeName = error.errorCodeName
            Log.w(TAG, "ExoPlayer error code=$errorCodeName")

            if (awaitingReady && !readyReached) {
                awaitingReady = false
                val cont = readyContinuation
                readyContinuation = null
                if (cont != null && cont.isActive) {
                    cont.resumeWithException(StreamPlaybackException(errorCodeName))
                }
            } else if (readyReached) {
                deliverCompletion(StreamCompletion.Failed(errorCodeName))
            }
        }
    }

    override suspend fun playUntilReady(stream: AudioStream) {
        withContext(mainDispatcher) {
            val player = ensurePlayerOnMain()
            requestAlarmAudioFocus()

            // Reset prior track state while ignoring the synchronous STATE_IDLE from stop().
            awaitingReady = false
            readyReached = false
            pendingCompletion = null
            clearContinuations(StreamPlaybackException(ERROR_SUPERSEDED))

            player.stop()
            player.clearMediaItems()

            val mediaSource = try {
                buildMediaSource(stream)
            } catch (_: Throwable) {
                stopOnMain()
                throw StreamPlaybackException(ERROR_MEDIA_SOURCE_BUILD)
            }

            currentTrackToken++
            val myToken = currentTrackToken
            awaitingReady = true

            suspendCancellableCoroutine<Unit> { continuation ->
                readyContinuation = continuation
                continuation.invokeOnCancellation {
                    runOnMainThread {
                        if (currentTrackToken == myToken) {
                            if (readyContinuation === continuation) {
                                readyContinuation = null
                            }
                            stopOnMain()
                        }
                    }
                }

                try {
                    player.volume = currentVolume
                    player.setMediaSource(mediaSource)
                    player.playWhenReady = true
                    player.prepare()
                } catch (_: Throwable) {
                    awaitingReady = false
                    readyContinuation = null
                    stopOnMain()
                    if (continuation.isActive) {
                        continuation.resumeWithException(StreamPlaybackException(ERROR_PREPARE_FAILED))
                    }
                }
            }
        }
    }

    override suspend fun awaitTrackCompletion(): StreamCompletion = withContext(mainDispatcher) {
        val buffered = pendingCompletion
        if (buffered != null) {
            pendingCompletion = null
            return@withContext buffered
        }

        val player = exoPlayer
        if (player == null || player.playbackState == Player.STATE_IDLE) {
            return@withContext StreamCompletion.Failed(ERROR_PLAYER_IDLE)
        }
        if (player.playbackState == Player.STATE_ENDED) {
            return@withContext StreamCompletion.Ended
        }

        suspendCancellableCoroutine { continuation ->
            completionContinuation = continuation
            continuation.invokeOnCancellation {
                runOnMainThread {
                    if (completionContinuation === continuation) {
                        completionContinuation = null
                    }
                }
            }
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        runOnMainThread {
            currentVolume = clamped
            runCatching {
                exoPlayer?.volume = clamped
            }.onFailure {
                Log.w(TAG, "Failed to update ExoPlayer volume")
            }
        }
    }

    override fun stop() {
        runOnMainThread {
            stopOnMain()
        }
    }

    override fun release() {
        runOnMainThread {
            stopOnMain()
            val player = exoPlayer
            exoPlayer = null
            if (player != null) {
                runCatching {
                    player.removeListener(playerListener)
                    player.release()
                }.onFailure {
                    Log.w(TAG, "Failed to release ExoPlayer cleanly")
                }
            }
        }
    }

    private fun ensurePlayerOnMain(): ExoPlayer {
        val existing = exoPlayer
        if (existing != null) return existing

        return ExoPlayer.Builder(context)
            .setAudioAttributes(media3AlarmAudioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(false)
            .build()
            .also { created ->
                created.addListener(playerListener)
                created.volume = currentVolume
                exoPlayer = created
            }
    }

    private fun buildMediaSource(stream: AudioStream): MediaSource {
        val userAgent = stream.headers.entries
            .firstOrNull { it.key.equals(HEADER_USER_AGENT, ignoreCase = true) }
            ?.value
        val requestProperties = stream.headers
            .filterKeys { !it.equals(HEADER_USER_AGENT, ignoreCase = true) }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(HTTP_CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(HTTP_READ_TIMEOUT_MS)
            .setAllowCrossProtocolRedirects(false)
        if (!userAgent.isNullOrBlank()) {
            httpDataSourceFactory.setUserAgent(userAgent)
        }
        if (requestProperties.isNotEmpty()) {
            httpDataSourceFactory.setDefaultRequestProperties(requestProperties)
        }

        val mediaItemBuilder = MediaItem.Builder().setUri(stream.url)
        resolveManifestMimeType(stream.mimeType)?.let { manifestMimeType ->
            mediaItemBuilder.setMimeType(manifestMimeType)
        }

        return DefaultMediaSourceFactory(httpDataSourceFactory)
            .createMediaSource(mediaItemBuilder.build())
    }

    private fun deliverCompletion(completion: StreamCompletion) {
        val cont = completionContinuation
        completionContinuation = null
        if (cont != null && cont.isActive) {
            cont.resume(completion)
        } else {
            pendingCompletion = completion
        }
    }

    private fun stopOnMain() {
        currentTrackToken++
        awaitingReady = false
        readyReached = false
        pendingCompletion = null
        clearContinuations(StreamPlaybackException(ERROR_STOPPED))

        val player = exoPlayer
        if (player != null) {
            runCatching {
                player.playWhenReady = false
                player.stop()
                player.clearMediaItems()
            }.onFailure {
                Log.w(TAG, "Error stopping ExoPlayer")
            }
        }
        abandonAlarmAudioFocus()
    }

    private fun clearContinuations(readyError: StreamPlaybackException) {
        val pendingReady = readyContinuation
        readyContinuation = null
        if (pendingReady != null && pendingReady.isActive) {
            pendingReady.resumeWithException(readyError)
        }

        val pendingWait = completionContinuation
        completionContinuation = null
        if (pendingWait != null && pendingWait.isActive) {
            pendingWait.resume(StreamCompletion.Failed(readyError.errorCode))
        }
    }

    private fun requestAlarmAudioFocus() {
        if (audioFocusRequest != null) return
        runCatching {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(platformAlarmAudioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                // Alarms must never yield or pause on transient notification focus loss.
                .setOnAudioFocusChangeListener { }
                .build()
            audioManager.requestAudioFocus(request)
            audioFocusRequest = request
        }.onFailure {
            Log.w(TAG, "Unable to request alarm audio focus; continuing ExoPlayer playback")
        }
    }

    private fun abandonAlarmAudioFocus() {
        val request = audioFocusRequest ?: return
        audioFocusRequest = null
        runCatching {
            audioManager.abandonAudioFocusRequest(request)
        }.onFailure {
            Log.w(TAG, "Unable to abandon alarm audio focus")
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    companion object {
        private const val TAG = "ExoPlayerAlarmStream"
        private const val HEADER_USER_AGENT = "User-Agent"
        private const val HTTP_CONNECT_TIMEOUT_MS = 6_000
        private const val HTTP_READ_TIMEOUT_MS = 6_000

        private const val ERROR_ENDED_BEFORE_READY = "ENDED_BEFORE_READY"
        private const val ERROR_IDLE_BEFORE_READY = "IDLE_BEFORE_READY"
        private const val ERROR_MEDIA_SOURCE_BUILD = "MEDIA_SOURCE_BUILD"
        private const val ERROR_PREPARE_FAILED = "PREPARE_FAILED"
        private const val ERROR_PLAYER_IDLE = "PLAYER_IDLE"
        private const val ERROR_STOPPED = "STOPPED"
        private const val ERROR_SUPERSEDED = "SUPERSEDED"
    }
}

/**
 * Preserves explicit manifest MIME types (HLS / DASH) while omitting progressive container
 * types so [DefaultMediaSourceFactory] can infer manifests from URLs and sniff Opus/M4A cleanly.
 */
@OptIn(UnstableApi::class)
internal fun resolveManifestMimeType(rawMimeType: String?): String? {
    val normalized = rawMimeType
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase(Locale.US)
        ?: return null
    return when (normalized) {
        MimeTypes.APPLICATION_M3U8.lowercase(Locale.US),
        "application/vnd.apple.mpegurl",
        -> MimeTypes.APPLICATION_M3U8
        MimeTypes.APPLICATION_MPD.lowercase(Locale.US) -> MimeTypes.APPLICATION_MPD
        else -> null
    }
}
