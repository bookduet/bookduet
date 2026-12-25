package org.bookduet.sources

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import okhttp3.Interceptor
import okhttp3.Response

/**
 * How far the clocks of servers are ahead of the phone's. Two devices that disagree about the time agree with the
 * server they both ask, so times are told to it by its own clock.
 */
class ServerClocks : Interceptor {
    private val ahead = ConcurrentHashMap<String, Long>()

    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request()).also { answer ->
        val there = answer.headers.getDate("Date")?.time ?: return@also
        // The server leaves out the part of a second.
        val difference = there + HalfASecond - answer.receivedResponseAtMillis
        ahead[chain.request().url.host] = if (abs(difference) < Nothing) 0 else difference
    }

    /** In milliseconds. 0 when they agree, or when the server at [host] hasn't said. */
    fun ahead(host: String?): Long = host?.let(ahead::get) ?: 0

    private companion object {
        const val HalfASecond = 500

        /** An answer may be that long on its way. */
        const val Nothing = 5_000L
    }
}
