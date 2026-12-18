package com.ytmalarm.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plays a guaranteed local fallback tone in a loop on [AudioAttributes.USAGE_ALARM].
 * Implementations must never throw.
 */
interface FallbackAudioController {
    /**
     * Starts looping the default system alarm tone (falling back to notification/ringtone).
     * Returns `true` if playback started, or `false` if no playable system tone succeeded.
     */
    fun start(): Boolean

    /**
     * Sets playback volume linearly in `[0f, 1f]` (used for the 2-second auto-stop fade-out).
     */
    fun setVolume(volume: Float)

    /**
     * Stops playback and releases all underlying audio resources. Safe to call repeatedly.
     */
    fun stop()

    val isPlaying: Boolean
}

/**
 * Pure helper implementing the ordered fallback tone resolution chain:
 * `TYPE_ALARM` -> `TYPE_NOTIFICATION` -> `TYPE_RINGTONE` (plus optional backup defaults),
 * deduplicated while preserving priority order.
 */
internal object FallbackToneSelector {

    val PRIMARY_RING_TYPES: List<Int> = listOf(
        RingtoneManager.TYPE_ALARM,
        RingtoneManager.TYPE_NOTIFICATION,
        RingtoneManager.TYPE_RINGTONE,
    )

    fun <T> selectOrderedCandidates(
        primaryResolver: (Int) -> T?,
        backupCandidates: List<T?> = emptyList(),
    ): List<T> {
        val ordered = LinkedHashSet<T>()
        for (type in PRIMARY_RING_TYPES) {
            val resolved = runCatching { primaryResolver(type) }.getOrNull()
            if (resolved != null) {
                ordered.add(resolved)
            }
        }
        for (backup in backupCandidates) {
            if (backup != null) {
                ordered.add(backup)
            }
        }
        return ordered.toList()
    }

    fun <T, P> startFirstPlayable(
        candidates: List<T>,
        starter: (T) -> P,
        onCandidateFailure: (T, Throwable) -> Unit = { _, _ -> },
    ): P? {
        for (candidate in candidates) {
            try {
                return starter(candidate)
            } catch (error: Throwable) {
                onCandidateFailure(candidate, error)
            }
        }
        return null
    }
}

@Singleton
class AndroidFallbackAudioController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioManager: AudioManager,
) : FallbackAudioController {

    private val lock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val alarmAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    override val isPlaying: Boolean
        get() = synchronized(lock) {
            runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)
        }

    override fun start(): Boolean {
        synchronized(lock) {
            stopInternal()
            requestAlarmAudioFocusLocked()

            val candidates = FallbackToneSelector.selectOrderedCandidates(
                primaryResolver = { ringType -> RingtoneManager.getDefaultUri(ringType) },
                backupCandidates = listOf(
                    Settings.System.DEFAULT_ALARM_ALERT_URI,
                    Settings.System.DEFAULT_NOTIFICATION_URI,
                    Settings.System.DEFAULT_RINGTONE_URI,
                ),
            )

            val startedPlayer = FallbackToneSelector.startFirstPlayable(
                candidates = candidates,
                starter = { uri -> createAndStartPlayer(uri) },
                onCandidateFailure = { _, error ->
                    Log.w(TAG, "Fallback tone candidate failed; trying next system tone", error)
                },
            )

            if (startedPlayer != null) {
                mediaPlayer = startedPlayer
                return true
            }

            Log.e(TAG, "All fallback system alarm tone candidates failed to start")
            abandonAlarmAudioFocusLocked()
            return false
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        synchronized(lock) {
            runCatching {
                mediaPlayer?.setVolume(clamped, clamped)
            }.onFailure { error ->
                Log.w(TAG, "Failed to update fallback audio volume", error)
            }
        }
    }

    override fun stop() {
        synchronized(lock) {
            stopInternal()
        }
    }

    private fun createAndStartPlayer(uri: Uri): MediaPlayer {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(alarmAudioAttributes)
            player.setDataSource(context, uri)
            player.isLooping = true
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Fallback MediaPlayer error what=$what extra=$extra")
                true
            }
            player.prepare()
            player.setVolume(1f, 1f)
            player.start()
            return player
        } catch (error: Throwable) {
            releasePlayerSafely(player)
            throw error
        }
    }

    private fun releasePlayerSafely(player: MediaPlayer) {
        try {
            player.reset()
        } catch (_: Throwable) {
            // Ignore cleanup errors on failed/stopped MediaPlayer.
        }
        try {
            player.release()
        } catch (_: Throwable) {
            // Ignore cleanup errors on failed/stopped MediaPlayer.
        }
    }

    private fun requestAlarmAudioFocusLocked() {
        runCatching {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(alarmAudioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                // Alarms must never yield or pause on transient notification focus loss.
                .setOnAudioFocusChangeListener { }
                .build()
            audioManager.requestAudioFocus(request)
            audioFocusRequest = request
        }.onFailure { error ->
            Log.w(TAG, "Unable to request alarm audio focus; continuing alarm playback", error)
        }
    }

    private fun abandonAlarmAudioFocusLocked() {
        val request = audioFocusRequest ?: return
        audioFocusRequest = null
        runCatching {
            audioManager.abandonAudioFocusRequest(request)
        }.onFailure { error ->
            Log.w(TAG, "Unable to abandon alarm audio focus", error)
        }
    }

    private fun stopInternal() {
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }.onFailure { error ->
                Log.w(TAG, "Error stopping fallback MediaPlayer", error)
            }
            releasePlayerSafely(player)
        }
        abandonAlarmAudioFocusLocked()
    }

    companion object {
        private const val TAG = "FallbackAudioController"
    }
}
