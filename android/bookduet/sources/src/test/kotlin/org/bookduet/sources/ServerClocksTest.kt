package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test

class ServerClocksTest {
    private val clocks = ServerClocks()
    private val http = OkHttpClient.Builder().addInterceptor(clocks).build()

    @Test
    fun `a server that is an hour ahead says so, and one that agrees is let be`() = MockWebServer().use { server ->
        server.start()
        fun asked(vararg headers: String): Long {
            server.enqueue(MockResponse(headers = headersOf(*headers)))
            http.newCall(Request.Builder().url(server.url("/")).build()).execute().close()
            return clocks.ahead(server.hostName)
        }
        assertThat(asked()).isEqualTo(0)
        assertThat(asked("Date", inMillis(3_600_000)).toDouble()).isWithin(3_000.0).of(3_600_000.0)
        assertThat(asked("Date", inMillis(0))).isEqualTo(0)
        assertThat(clocks.ahead("another.example")).isEqualTo(0)
        assertThat(clocks.ahead(null)).isEqualTo(0)
    }

    private fun inMillis(millis: Long) = DateTimeFormatter.RFC_1123_DATE_TIME
        .format(Instant.ofEpochMilli(System.currentTimeMillis() + millis).atOffset(ZoneOffset.UTC))
}
