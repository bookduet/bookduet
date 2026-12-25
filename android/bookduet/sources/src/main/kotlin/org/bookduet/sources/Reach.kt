package org.bookduet.sources

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
    private class Server(val id: String?, at: HttpUrl, val details: ConnectionDetails, scattered: Boolean = false) {
        val address = if (scattered) at.root() else at
        val home = details.atHome?.let { addressesOf(it).firstOrNull() }?.let { if (scattered) it.root() else it }
        val both = listOfNotNull(address, home)
    }

    /** A server the reader is trying to connect now. It isn't in the database yet. */
    @Volatile private var tried: Server? = null

    @Volatile private var known: List<Server>? = null
    private val homes = ConcurrentHashMap<HttpUrl, Pair<Boolean, Long>>()
    private val trust = Trust(bare.hostnameVerifier) { host, port ->
        servers().find { server -> server.both.any { it.host == host && it.port == port } }?.details
    }

    internal val clocks = ServerClocks()

    val http: OkHttpClient = bare.newBuilder()
        .sslSocketFactory(trust, trust.phone)
        .hostnameVerifier(trust)
        .readTimeout(Patience, TimeUnit.SECONDS)
        .addNetworkInterceptor(KeepSecrets)
        // First of all, so that what the tests put in between sees the finished request.
        .apply { interceptors().addAll(0, listOf(clocks, Interceptor(::proceed), Signing(::loginAt))) }
        .build()

    /** Something was connected, changed or removed. */
    fun changed() {
        known = null
        http.connectionPool.evictAll()
    }

    /** The address that answers of those [typed] may mean. */
    @Suppress("ThrowsCount") // One for each thing that is wrong with an address.
    suspend fun find(typed: String, details: ConnectionDetails): HttpUrl {
        val all = addressesOf(typed).ifEmpty { throw SourceProblem.NotAnAddress() }
        if (all.size == 1) return all.single()
        val problems = mutableListOf<SourceProblem>()
        val address = all.find { address ->
            try {
                trying(address, details) { Web(http, address).ask(address) }
                true
            } catch (none: SourceProblem.Unreachable) {
                problems += none
                false
            }
        } ?: throw problems.first()
        if (!address.isHttps && !isHome(address.host)) throw SourceProblem.NotEncrypted(address)
        return address
    }

    /** Runs [connect] with [details] in force for [address]. */
    suspend fun <T> trying(address: HttpUrl, details: ConnectionDetails, connect: suspend () -> T): T = try {
        tried = Server(null, address, details)
        connect()
    } finally {
        tried = null
    }

    private fun servers(): List<Server> = listOfNotNull(tried) + (known ?: load().also { known = it })

    private fun load() = runBlocking {
        connections.all().first().mapNotNull { connected ->
            val address = connected.address?.toHttpUrlOrNull() ?: return@mapNotNull null
            val scattered = sources.value.kinds.find { it.id == connected.kind }?.scattered == true
            Server(connected.id, address, detailsOf(secrets.of(connected.id)), scattered)
        }.sortedByDescending { it.address.pathSize } // One may be inside another: "/" and "/audio".
    }

    private fun loginAt(address: HttpUrl): Login? =
        servers().find { it.id != null && it.both.any(address::isUnder) }?.id?.let { id ->
            runBlocking { sources.value.source(id) }?.login
        }

    private fun proceed(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val server = servers().find { asked.url.isUnder(it.address) } ?: return chain.proceed(asked)
        val headers = asked.headers.newBuilder().apply { server.details.headers.forEach(::set) }.build()
        val request = asked.newBuilder().headers(headers).build().keepFor(server.address, server.details.headers.keys)
        val home = server.home?.takeIf(::answers)
        try {
            if (home == null) return chain.proceed(request)
            val there = asked.url.moved(server.address, home)
            return try {
                chain.proceed(request.newBuilder().url(there).build().keepFor(home, server.details.headers.keys))
            } catch (_: IOException) {
                // The reader has just left home.
                homes[home] = false to System.nanoTime()
                chain.proceed(request)
            }
        } catch (problem: SSLException) {
            val certificate = trust.refusedBy(asked.url.host, asked.url.port) ?: throw problem
            throw UntrustedServer(certificate, problem)
        }
    }

    /** Whether the server is at [home] now. It is asked again after a minute, not for each cover. */
    private fun answers(home: HttpUrl): Boolean {
        val now = System.nanoTime()
        homes[home]?.let { (there, at) -> if (now - at < Minute) return there }
        val there = try {
            Socket().use { it.connect(InetSocketAddress(home.host, home.port), HomePatience) }
            true
        } catch (_: IOException) {
            false
        }
        homes[home] = there to now
        return there
    }

    private companion object {
        const val Patience = 30L
        const val HomePatience = 700
        val Minute = TimeUnit.MINUTES.toNanos(1)
    }
}
