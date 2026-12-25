package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class WebTest {

    @Serializable
    data class Named(val name: String)

    private val server = MockWebServer()
    private val web by lazy { Web(OkHttpClient(), server.url("/books")) }

    @Before
    fun start() = server.start()

    @After
    fun close() = server.close()

    private fun answer(code: Int, body: String = "") = server.enqueue(MockResponse(code, body = body))

    private inline fun <reified T : Throwable> problem(): T =
        assertThrows(T::class.java) { runBlocking { web.get<Named>("api/x") } }

    @Test
    fun `it asks under its address`() = runBlocking<Unit> {
        answer(200, """{"name": "Белая гвардия", "more": 1}""")
        assertThat(web.get<Named>("/api/x", "text" to "а б", "none" to null).name).isEqualTo("Белая гвардия")
        assertThat(server.takeRequest().url.toString()).endsWith("/books/api/x?text=%D0%B0%20%D0%B1")
    }

    @Test
    fun `every failure is a problem the reader can do something about`() {
        answer(401)
        problem<SourceProblem.WrongLogin>()
        answer(404)
        problem<SourceProblem.NotFound>()
        answer(200, "<!DOCTYPE html><title>Hello</title>")
        problem<SourceProblem.OtherServer>()
        answer(200, """{"title": "another server's"}""")
        problem<SourceProblem.OtherServer>()
        answer(502)
        problem<SourceProblem.Unreachable>()
        answer(500)
        problem<SourceProblem.Broken>()
        server.close()
        assertThat(problem<SourceProblem.Unreachable>().port).isEqualTo(server.port)
    }
}
