package org.bookduet.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.request.ImageRequest
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class CoverLoaderTest {
    private val server = MockWebServer().apply { start() }
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val mine = server.url("/covers/1").toString()

    private val source = object : Source {
        override fun books(): Flow<List<FoundBook>> = emptyFlow()

        override suspend fun open(copy: Copy): Opened = throw SourceProblem.NotFound()

        override suspend fun cover(address: String) =
            Opened.There(address.toHttpUrl(), headersOf("Authorization", "Bearer key")).takeIf { address == mine }
    }
    private val sources = object : Sources {
        override val kinds = emptySet<SourceKind>()
        override val connected = flowOf(listOf(Connected("s", "kind", "Mine", addedAt = 0)))

        override suspend fun source(id: String) = source

        override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?) = error("not asked")

        override suspend fun check(id: String?) = Unit

        override suspend fun remove(id: String) = Unit
    }

    @After
    fun close() = server.close()

    private fun ask(address: String) = runBlocking {
        server.enqueue(MockResponse(code = 404))
        coverLoader(context, OkHttpClient()) { sources }
            .execute(ImageRequest.Builder(context).data(address).build())
    }

    private fun loginSentTo(address: String): String? {
        ask(address)
        return server.takeRequest().headers["Authorization"]
    }

    @Test
    fun `a cover that couldn't be had is asked for again`() {
        repeat(2) { ask(mine) }
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `a source's own cover is asked for with its login`() {
        assertThat(loginSentTo(mine)).isEqualTo("Bearer key")
    }

    @Test
    fun `nobody else gets the login`() {
        assertThat(loginSentTo(server.url("/other").toString())).isNull()
    }
}
