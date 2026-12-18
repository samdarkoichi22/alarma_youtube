package com.ytmalarm.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ytmalarm.app.ui.alarms.AlarmEditorScreen
import com.ytmalarm.app.ui.alarms.AlarmsScreen
import com.ytmalarm.app.ui.settings.SettingsScreen
import com.ytmalarm.app.ui.ytm.YtmAccountScreen
import com.ytmalarm.app.ui.ytm.YtmAccountViewModel
import com.ytmalarm.app.ui.ytm.YtmLoginWebViewScreen
import kotlinx.serialization.Serializable

/** Rutas type-safe (Navigation Compose 2.9). */
@Serializable
data object AlarmsRoute

@Serializable
data class AlarmEditorRoute(val alarmId: Long = NO_ALARM_ID) {
    companion object {
        const val NO_ALARM_ID = -1L
    }
}

@Serializable
data object YtmAccountRoute

@Serializable
data object YtmLoginRoute

@Serializable
data object SettingsRoute

@Composable
fun AppNavHost(
    onOpenRingingScreen: () -> Unit,
    onStopRingingAlarm: () -> Unit,
    onStartAlarmPreview: (
        label: String,
        playlistId: String?,
        playlistTitle: String?,
        shufflePlaylist: Boolean,
    ) -> Unit,
    onStartOfflineFallbackTest: () -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = AlarmsRoute,
        modifier = modifier,
    ) {
        composable<AlarmsRoute> {
            AlarmsScreen(
                onCreateAlarm = { navController.navigate(AlarmEditorRoute()) },
                onEditAlarm = { alarmId -> navController.navigate(AlarmEditorRoute(alarmId = alarmId)) },
                onOpenYtmAccount = { navController.navigate(YtmAccountRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
                onOpenRingingScreen = onOpenRingingScreen,
                onStopRingingAlarm = onStopRingingAlarm,
            )
        }
        composable<AlarmEditorRoute> {
            AlarmEditorScreen(
                onNavigateBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
                onTestAlarmPreview = onStartAlarmPreview,
            )
        }
        composable<YtmAccountRoute> {
            YtmAccountScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenLogin = { navController.navigate(YtmLoginRoute) },
            )
        }
        composable<YtmLoginRoute> { backStackEntry ->
            // El ViewModel de la pantalla de cuenta sobrevive mientras el login está abierto, de modo
            // que guardar la sesión y sincronizar continúa tras cerrar el WebView.
            val accountEntry = remember(backStackEntry) {
                navController.getBackStackEntry<YtmAccountRoute>()
            }
            val accountViewModel: YtmAccountViewModel = hiltViewModel(accountEntry)
            YtmLoginWebViewScreen(
                onCookiesCaptured = accountViewModel::onLoginCookiesCaptured,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onTestOfflineFallback = onStartOfflineFallbackTest,
            )
        }
    }
}
