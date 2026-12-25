package org.bookduet.sources

import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.SourceKind.ConnectionDetails

/**
 * Where a server of this [kind] may be at home: under [address], and what the reader connected is [at] there. Other
 * [details] make it another question whether it is.
 */
internal data class Home(
    val address: HttpUrl,
    val at: HttpUrl,
    val kind: SourceKind?,
    val details: ConnectionDetails
)

/** Which servers are at home now. */
internal class Homes(private val http: () -> OkHttpClient) {
    /** Whether it was there, and when it was asked. */
    @Volatile private var known = ConcurrentHashMap<Home, Pair<Boolean, Long>>()

    /** On another network anything may have the address that a server has at home: it is asked again. */
    fun follow(networks: ConnectivityManager) = networks.registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
            // A new map, so that who still asks on the old network doesn't write in it.
            override fun onAvailable(network: Network) {
                known = ConcurrentHashMap()
            }
        }
    )

    /** It is asked again after a minute, not for each cover. */
    fun isThere(home: Home): Boolean {
        val known = known
        // A clock that goes on while the phone sleeps: it may wake up somewhere else.
        val now = SystemClock.elapsedRealtime()
        known[home]?.let { (there, at) -> if (now - at < Minute) return there }
        val there = listens(home.address) && runBlocking(InRequest) { shows(home) }
        known[home] = there to now
        return there
    }

    /** It didn't answer, though it was there a moment ago: the reader has just gone out. */
    fun left(home: Home) {
        known[home] = false to SystemClock.elapsedRealtime()
    }

    private fun listens(address: HttpUrl) = try {
        Socket().use { it.connect(InetSocketAddress(address.host, address.port), Patience) }
        true
    } catch (_: IOException) {
        false
    }

    /**
     * Whether it is the right server, before anything secret goes there. Its certificate says so, or else what it
     * answers: on another network the address may be anyone's.
     */
    private suspend fun shows(home: Home): Boolean {
        if (!home.at.isHttps) return home.kind?.isAt("${home.at}") == true
        return try {
            Web(http(), home.at).ask(home.at)
            true
        } catch (_: SourceProblem) {
            false
        }
    }

    private companion object {
        const val Patience = 700
        val Minute = TimeUnit.MINUTES.toMillis(1)
    }
}
