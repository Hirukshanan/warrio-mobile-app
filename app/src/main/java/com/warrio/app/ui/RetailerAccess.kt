package com.warrio.app.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.warrio.app.data.RetailerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.withIndex

internal enum class RetailerAccess { Checking, Hidden, Active }

internal fun retailerAccessStates(
    retailer: RetailerRepository?,
    connectivity: Flow<Boolean>,
): Flow<RetailerAccess> {
    if (retailer == null) return flowOf(RetailerAccess.Hidden)

    // Check once at sign-in. Only a failed check needs to wait for a reconnect.
    return connectivity.distinctUntilChanged().withIndex().transformWhile { (index, online) ->
        if (index > 0 && !online) return@transformWhile true
        val active = try {
            retailer.hasAccess()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        emit(if (active == true) RetailerAccess.Active else RetailerAccess.Hidden)
        active == null // Stop collecting on either a confirmed customer or a retailer.
    }
}

internal fun networkConnectivity(context: Context): Flow<Boolean> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    if (manager == null) {
        trySend(false)
        close()
        return@callbackFlow
    }
    val initialNetwork = manager.activeNetwork
    val callback = object : ConnectivityManager.NetworkCallback() {
        private var currentNetwork = initialNetwork

        override fun onAvailable(network: Network) {
            // A direct Wi-Fi/mobile handoff may not report a loss first.
            if (network != currentNetwork) trySend(false)
            currentNetwork = network
            // Before Android 8, an initial capabilities callback is not guaranteed.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) trySend(true)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            if (network == currentNetwork) {
                trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            }
        }

        override fun onLost(network: Network) {
            if (network == currentNetwork) {
                currentNetwork = null
                trySend(false)
            }
        }
    }
    val initial = manager.getNetworkCapabilities(initialNetwork)
    trySend(initial?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.catch { error ->
    // If Android cannot register a callback, still allow the initial access check.
    if (error !is RuntimeException || error is CancellationException) throw error
    emit(false)
}
