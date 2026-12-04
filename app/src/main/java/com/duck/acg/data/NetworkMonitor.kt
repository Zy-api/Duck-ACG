package com.duck.acg.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class NetKind { WIFI, CELLULAR, ETHERNET, NONE }

data class NetState(
    val kind: NetKind,
    val validated: Boolean
) {
    val online: Boolean get() = kind != NetKind.NONE && validated
}

class NetworkMonitor(context: Context) {

    private val app = context.applicationContext
    private val cm: ConnectivityManager? =
        runCatching { app.getSystemService(ConnectivityManager::class.java) }.getOrNull()

    fun current(): NetState = snapshot(cm)

    val changes: Flow<NetState> = callbackFlow {
        trySend(snapshot(cm))
        val manager = cm
        if (manager == null) {
            awaitClose { }
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(snapshot(manager))
            }

            override fun onLost(network: Network) {
                trySend(snapshot(manager))
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(snapshot(manager))
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { manager.registerNetworkCallback(request, callback) }
            .onFailure { trySend(snapshot(manager)) }
        awaitClose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()

    companion object {
        fun snapshot(cm: ConnectivityManager?): NetState {
            if (cm == null) return NetState(NetKind.NONE, false)
            return runCatching {
                var wifi = false
                var ethernet = false
                var cellular = false
                var online = false
                for (network in cm.allNetworks) {
                    val caps = cm.getNetworkCapabilities(network) ?: continue
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                    online = true
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = true
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) ethernet = true
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) cellular = true
                }
                if (!online) {
                    val network = cm.activeNetwork ?: return@runCatching NetState(NetKind.NONE, false)
                    val caps = cm.getNetworkCapabilities(network) ?: return@runCatching NetState(NetKind.NONE, false)
                    online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                }
                val kind = when {
                    wifi -> NetKind.WIFI
                    ethernet -> NetKind.ETHERNET
                    cellular -> NetKind.CELLULAR
                    online -> NetKind.WIFI
                    else -> NetKind.NONE
                }
                NetState(kind, kind != NetKind.NONE)
            }.getOrDefault(NetState(NetKind.NONE, false))
        }
    }
}
