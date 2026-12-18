package com.ytmalarm.app.service

import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.ytmalarm.app.core.database.entity.AlarmEntity

/**
 * Coordinates [PowerManager.PARTIAL_WAKE_LOCK] acquisition and release across the
 * [AlarmReceiver] -> [AlarmPlaybackService] handoff so the CPU never sleeps while an alarm
 * is starting or ringing, while always enforcing bounded safety timeouts.
 */
object AlarmWakeLockHolder {

    private const val TAG = "AlarmWakeLockHolder"
    private const val RECEIVER_WAKELOCK_TAG = "YTMAlarm:AlarmReceiver"
    private const val SERVICE_WAKELOCK_TAG = "YTMAlarm:AlarmPlaybackService"

    const val RECEIVER_WAKELOCK_TIMEOUT_MS = 10_000L

    private val lock = Any()
    private var receiverWakeLock: PowerManager.WakeLock? = null
    private var serviceWakeLock: PowerManager.WakeLock? = null

    fun acquireReceiverWakeLock(context: Context) {
        synchronized(lock) {
            val wakeLock = receiverWakeLock ?: createWakeLock(context, RECEIVER_WAKELOCK_TAG).also {
                receiverWakeLock = it
            }
            runCatching {
                wakeLock?.acquire(RECEIVER_WAKELOCK_TIMEOUT_MS)
            }.onFailure { error ->
                Log.w(TAG, "Failed to acquire receiver WakeLock", error)
            }
        }
    }

    fun releaseReceiverWakeLock() {
        synchronized(lock) {
            releaseSafely(receiverWakeLock)
            receiverWakeLock = null
        }
    }

    fun acquireServiceWakeLock(context: Context, durationMinutes: Int) {
        val safeMinutes = durationMinutes.coerceIn(
            AlarmEntity.MIN_DURATION_MINUTES,
            AlarmEntity.MAX_DURATION_MINUTES,
        )
        val timeoutMs = (safeMinutes + 1L) * 60_000L
        synchronized(lock) {
            val wakeLock = serviceWakeLock ?: createWakeLock(context, SERVICE_WAKELOCK_TAG).also {
                serviceWakeLock = it
            }
            runCatching {
                wakeLock?.acquire(timeoutMs)
            }.onFailure { error ->
                Log.w(TAG, "Failed to acquire service WakeLock", error)
            }
        }
    }

    fun releaseServiceWakeLock() {
        synchronized(lock) {
            releaseSafely(serviceWakeLock)
            serviceWakeLock = null
        }
    }

    fun releaseAll() {
        synchronized(lock) {
            releaseSafely(serviceWakeLock)
            serviceWakeLock = null
            releaseSafely(receiverWakeLock)
            receiverWakeLock = null
        }
    }

    private fun createWakeLock(context: Context, tag: String): PowerManager.WakeLock? {
        val powerManager = context.applicationContext.getSystemService(PowerManager::class.java)
            ?: return null
        return powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply {
            setReferenceCounted(false)
        }
    }

    private fun releaseSafely(wakeLock: PowerManager.WakeLock?) {
        if (wakeLock == null) return
        runCatching {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }.onFailure { error ->
            Log.w(TAG, "Failed to release WakeLock", error)
        }
    }
}
