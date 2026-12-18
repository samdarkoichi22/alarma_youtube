package com.ytmalarm.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.ytmalarm.app.service.AlarmNotificationHelper
import com.ytmalarm.app.service.AlarmScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class AlarmPermissionsStatus(
    val notificationsGranted: Boolean = true,
    val exactAlarmsGranted: Boolean = true,
    val fullScreenIntentGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = true,
) {
    val allGranted: Boolean
        get() = notificationsGranted &&
            exactAlarmsGranted &&
            fullScreenIntentGranted &&
            batteryOptimizationIgnored

    val missingCount: Int
        get() = listOf(
            notificationsGranted,
            exactAlarmsGranted,
            fullScreenIntentGranted,
            batteryOptimizationIgnored,
        ).count { !it }
}

interface AlarmPermissionsChecker {
    fun check(): AlarmPermissionsStatus
}

@Singleton
class AndroidAlarmPermissionsChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alarmScheduler: AlarmScheduler,
    private val alarmNotificationHelper: AlarmNotificationHelper,
) : AlarmPermissionsChecker {

    override fun check(): AlarmPermissionsStatus {
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val powerManager = context.getSystemService(PowerManager::class.java)
        val batteryOptimizationIgnored =
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true

        return AlarmPermissionsStatus(
            notificationsGranted = notificationsGranted,
            exactAlarmsGranted = alarmScheduler.canScheduleExactAlarms(),
            fullScreenIntentGranted = alarmNotificationHelper.canUseFullScreenIntent(),
            batteryOptimizationIgnored = batteryOptimizationIgnored,
        )
    }
}
