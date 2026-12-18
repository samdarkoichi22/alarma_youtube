package com.ytmalarm.app.core.network

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import javax.inject.Inject
import javax.inject.Singleton

/** Verifica conectividad real a internet antes de intentar operaciones de red o streaming. */
interface NetworkMonitor {
    fun hasValidatedInternet(): Boolean
}

@Singleton
class AndroidNetworkMonitor @Inject constructor(
    private val connectivityManager: ConnectivityManager,
) : NetworkMonitor {

    override fun hasValidatedInternet(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
