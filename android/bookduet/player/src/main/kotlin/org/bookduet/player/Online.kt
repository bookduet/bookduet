package org.bookduet.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Knows when the phone gets a connection. */
@Inject
internal class Online(context: Context) {
    private val networks = context.getSystemService(ConnectivityManager::class.java)

    private val found = callbackFlow {
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        networks.registerDefaultNetworkCallback(listener)
        awaitClose { networks.unregisterNetworkCallback(listener) }
    }

    /** Waits [atMost] milliseconds, or until there is another connection than now. */
    suspend fun waitForChange(atMost: Long) {
        // The connection there is now is told of at once.
        val known = if (networks.activeNetwork == null) 0 else 1
        withTimeoutOrNull(atMost) { found.drop(known).first() }
    }
}
