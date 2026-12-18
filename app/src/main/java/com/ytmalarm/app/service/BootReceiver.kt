package com.ytmalarm.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import com.ytmalarm.app.data.alarm.AlarmRepository
import com.ytmalarm.app.service.di.IoDispatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Reschedules all enabled alarms after device reboot, time/timezone changes, or app updates.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var alarmRepository: AlarmRepository

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) {
            return
        }

        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            // Room database lives in credential-encrypted storage; BOOT_COMPLETED will run once unlocked.
            Log.i(TAG, "Skipping alarm reschedule while user storage is locked for action=$action")
            return
        }

        val pendingResult = goAsync()
        val receiverScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        receiverScope.launch {
            try {
                val count = withTimeoutOrNull(RESCHEDULE_TIMEOUT_MS) {
                    alarmRepository.rescheduleAllEnabledAlarms()
                }
                if (count == null) {
                    Log.w(TAG, "Timed out rescheduling alarms for action=$action")
                } else {
                    Log.i(TAG, "Rescheduled $count enabled alarms for action=$action")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Failed to reschedule alarms for action=$action", error)
            } finally {
                pendingResult.finish()
                receiverScope.cancel()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
        private const val RESCHEDULE_TIMEOUT_MS = 8_000L

        internal val SUPPORTED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
