package com.ryuto.encore.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NetworkKind { UNMETERED, METERED, OFFLINE }

class NetworkPolicy(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    private val _kind = MutableStateFlow(read())
    val kind: StateFlow<NetworkKind> = _kind.asStateFlow()

    init {
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                _kind.value = kindOf(capabilities)
            }

            override fun onLost(network: Network) {
                _kind.value = NetworkKind.OFFLINE
            }
        })
    }

    fun current(): NetworkKind = read()

    fun isUnmetered(): Boolean = current() == NetworkKind.UNMETERED

    /** WorkManager の NetworkType.UNMETERED と同じ基準（従量課金の Wi‑Fi は含まない）。 */
    fun isNotMeteredStrictly(): Boolean =
        capabilities()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

    private fun capabilities(): NetworkCapabilities? =
        connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)

    private fun read(): NetworkKind = capabilities()?.let(::kindOf) ?: NetworkKind.OFFLINE

    private fun kindOf(c: NetworkCapabilities): NetworkKind = when {
        !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkKind.OFFLINE
        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.UNMETERED
        else -> NetworkKind.METERED
    }
}
