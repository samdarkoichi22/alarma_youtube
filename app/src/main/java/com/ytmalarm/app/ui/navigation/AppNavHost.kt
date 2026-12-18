package com.ytmalarm.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ytmalarm.app.ui.ytm.YtmAccountScreen
import com.ytmalarm.app.ui.ytm.YtmAccountViewModel
import com.ytmalarm.app.ui.ytm.YtmLoginWebViewScreen
import kotlinx.serialization.Serializable

/** Rutas type-safe (Navigation Compose 2.9). */
@Serializable
data object HomeRoute

@Serializable
data object YtmAccountRoute

@Serializable
data object YtmLoginRoute

@Composable
fun AppNavHost(
    homeContent: @Composable (onOpenYtmAccount: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
    ) {
        composable<HomeRoute> {
            homeContent { navController.navigate(YtmAccountRoute) }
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
    }
}
