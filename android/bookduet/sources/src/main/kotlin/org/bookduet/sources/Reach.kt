package org.bookduet.sources

import android.net.ConnectivityManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.store.Connections

/** The HTTP client as the app starts it, before [Reach] knows the reader's servers. */
@Qualifier
annotation class Bare

@BindingContainer
@ContributesTo(AppScope::class)
object ReachParts {
    /** The one everything uses. */
    @Provides fun http(reach: Reach): OkHttpClient = reach.http

    @Provides fun clocks(reach: Reach): ServerClocks = reach.clocks
}

/**
 * How the reader's servers are reached. Whatever asks the shared [http] client for something at the address of a
 * source, be it a list, a cover or a stream, gets the source's login, its extra headers and its certificate, and goes
 * to its address at home while that one answers.
 */
@SingleIn(AppScope::class)
@Inject
class Reach(
    @Bare bare: OkHttpClient,
    private val connections: Connections,
    private val secrets: Secrets,
    private val sources: Lazy<Sources>
) {
    private class Server(val id: String?, at: HttpUrl, val details: ConnectionDetails, kind: SourceKind?) {
        private val isScattered = kind?.scattered == true
        val address = if (isScattered) at.root() else at

        /** Without a scheme there are two guesses. */
        val homes = details.atHome?.let(::addressesOf).orEmpty().map { if (isScattered) it.root() else it }
            .filter { it != address }.map { Home(it, at.moved(address, it), kind, details) }
        val all = listOf(address) + homes.map { it.address }
    }

    /** A server the reader is trying to connect now. It isn't in the database yet. */
    @Volatile private var tried: Server? = null

    @Volatile private var known: List<Server>? = null
    private val homes = Homes { http }
    private val trust = Trust(bare.hostnameVerifier) { host, port ->
        servers().find { server -> server.all.any { it.host == host && it.port == port } }?.details
    }

    internal val clocks = ServerClocks()

    val http: OkHttpClient = bare.newBuilder()
        .sslSocketFactory(trust, trust.phone)
        .hostnameVerifier(trust)
        .readTimeout(Patience, TimeUnit.SECONDS)
        .keepSecrets()
        // First of all, so that what the tests put in between sees the finished request.
        .apply { interceptors().addAll(0, listOf(clocks, Interceptor(::proceed), Signing(::loginAt))) }
        .build()

    /** Something was connected, changed or removed. */
    suspend fun changed() {
        known = null
        hangUp()
    }

    /**
     * To close a connection may write to it, which Android doesn't let the thread of the screens do. Whoever calls this
     * goes on after it, also when the screen was left: one context in the other, as a change of thread ends it.
     */
    private suspend fun hangUp() = withContext(NonCancellable) {
        withContext(Dispatchers.IO) { http.connectionPool.evictAll() }
    }

    fun follow(networks: ConnectivityManager) = homes.follow(networks)

    /** The address that answers of those [typed] may mean. */
    @Suppress("ThrowsCount") // One for each thing that is wrong with an address.
    suspend fun find(typed: String, details: ConnectionDetails, kind: SourceKind? = null): HttpUrl {
        val all = addressesOf(typed).ifEmpty { throw SourceProblem.NotAnAddress() }
        if (all.size == 1) return all.single()
        val problems = mutableListOf<SourceProblem>()
        val address = all.find { address ->
            // The reader hasn't agreed yet to send anything unencrypted.
            val shown = if (address.isOpen()) ConnectionDetails() else details
            try {
                trying(address, shown, kind) { Web(http, address).ask(address) }
                true
            } catch (none: SourceProblem.Unreachable) {
                problems += none
                false
            }
        } ?: throw problems.first()
        if (address.isOpen()) throw SourceProblem.NotEncrypted(address)
        return address
    }

    private fun HttpUrl.isOpen() = !isHttps && !isHome(host)

    /** Runs [connect] with [details] in force for the server of this [kind] at [address]. */
    suspend fun <T> trying(
        address: HttpUrl,
        details: ConnectionDetails,
        kind: SourceKind? = null,
        connect: suspend () -> T
    ): T = try {
        tried = Server(null, address, details, kind)
        connect()
    } finally {
        tried = null
        // The next try may come with other certificates, which only a new connection shows.
        hangUp()
    }

    private fun servers(): List<Server> = listOfNotNull(tried) + (known ?: load().also { known = it })

    private fun load() = runBlocking {
        connections.all().first().mapNotNull { connected ->
            val address = connected.address?.toHttpUrlOrNull() ?: return@mapNotNull null
            val kind = sources.value.kinds.find { it.id == connected.kind }
            Server(connected.id, address, detailsOf(secrets.of(connected.id)), kind)
        }.sortedByDescending { it.address.pathSize } // One may be inside another: "/" and "/audio".
    }

    private fun loginAt(address: HttpUrl): Login? =
        servers().find { it.id != null && it.all.any(address::isUnder) }?.id?.let { id ->
            runBlocking { sources.value.source(id) }?.login
        }

    private fun proceed(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val server = servers().find { asked.url.isUnder(it.address) } ?: return chain.proceed(asked)
        val headers = asked.headers.newBuilder().apply { server.details.headers.forEach(::set) }.build()
        val request = asked.newBuilder().headers(headers).build()
        // What asks whether the server is at home is there already.
        val home = server.homes.find { !asked.url.isUnder(it.address) && homes.isThere(it) }
        try {
            if (home == null) return chain.proceed(request)
            return try {
                chain.proceed(request.newBuilder().url(asked.url.moved(server.address, home.address)).build())
            } catch (problem: IOException) {
                if (chain.call().isCanceled()) throw problem
                homes.left(home)
                chain.proceed(request)
            }
        } catch (problem: SSLException) {
            val certificate = trust.refusedBy(asked.url.host, asked.url.port)
            throw certificate?.let { UntrustedServer(it, problem) } ?: problem
        }
    }

    private companion object {
        const val Patience = 30L
    }
}
