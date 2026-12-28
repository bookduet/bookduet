package org.bookduet.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.bookduet.ratings.Connection

@ContributesBinding(AppScope::class)
@Inject
class PhoneConnection(private val app: Application) : Connection {
    override val online: Flow<Boolean> get() = (app as DuetApplication).online
}

/** Whether there is a network, as long as somebody wants to know. */
internal fun networkOf(context: Context): Flow<Boolean> = callbackFlow {
    val network = context.getSystemService(ConnectivityManager::class.java)
    trySend(network.activeNetwork != null)
    val watch = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(true)
        }

        override fun onLost(network: Network) {
            trySend(false)
        }
    }
    network.registerDefaultNetworkCallback(watch)
    awaitClose { network.unregisterNetworkCallback(watch) }
}.distinctUntilChanged()
