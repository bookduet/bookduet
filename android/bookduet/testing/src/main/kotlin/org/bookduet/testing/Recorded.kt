package org.bookduet.testing

import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.bookduet.sources.Signing
import org.junit.rules.ExternalResource

/** A server with recorded answers. What it wasn't told, it hasn't got: 404. */
class Recorded : ExternalResource() {
    val server = MockWebServer()
    private val answers = CopyOnWriteArrayList<(RecordedRequest) -> MockResponse?>()

    /** Everything that was asked, as "GET /path?query". */
    val asked = CopyOnWriteArrayList<String>()
    val sent get() = bodies.map { it.second }
    private val bodies = CopyOnWriteArrayList<Pair<String, String>>()

    /** What was sent to every address with [part] in it. */
    fun sentTo(part: String): List<String> = bodies.filter { part in it.first }.map { it.second }

    /** Answers what starts with [start], such as "GET /api/books". What was said last goes first. */
    fun answer(start: String, body: String, code: Int = 200, vararg headers: String) = answerWith { request ->
        MockResponse(code, headersOf(*headers), body).takeIf { lineOf(request).startsWith(start) }
    }

    fun answerWith(answer: (RecordedRequest) -> MockResponse?) = answers.add(0, answer)

    /** Asks this server instead of any other: "https://site/path" is asked of it as "/site/path". */
    val http: OkHttpClient =
        OkHttpClient().newBuilder().addInterceptor(Signing()).addInterceptor(Interceptor(::hereInstead)).build()

    private fun hereInstead(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val here = server.url("/${asked.url.host}${asked.url.encodedPath}").newBuilder()
            .encodedQuery(asked.url.encodedQuery).build()
        return chain.proceed(asked.newBuilder().url(here).build()).newBuilder().request(asked).build()
    }

    override fun before() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += lineOf(request)
                request.body?.utf8()?.let { bodies += lineOf(request) to it }
                return answers.firstNotNullOfOrNull { it(request) } ?: MockResponse(NotFound)
            }
        }
        server.start()
    }

    override fun after() = server.close()

    private fun lineOf(request: RecordedRequest) = "${request.method} ${request.target}"

    private companion object {
        const val NotFound = 404
    }
}
