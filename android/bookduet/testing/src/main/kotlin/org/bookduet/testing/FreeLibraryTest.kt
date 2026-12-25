// These are tests, though they are in no folder of tests.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.testing

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Opened
import org.bookduet.sources.Signing
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What every free library must do, tried against recorded answers from the folder of the test's resources with its
 * name. [liveSite] tries the real one, when LIVE_<ID> has the words to look for.
 */
@RunWith(RobolectricTestRunner::class)
abstract class FreeLibraryTest {

    /** Stands for every site: "https://site/path" is asked of it as "/site/path". */
    @get:Rule
    val server = Recorded()
    protected val http: OkHttpClient =
        OkHttpClient().newBuilder().addInterceptor(Signing()).addInterceptor(Interceptor(::hereInstead)).build()
    protected abstract val library: FreeLibrary

    /** The library with a client that isn't kept from the real site. */
    protected abstract fun library(http: OkHttpClient): FreeLibrary

    /** Lets the library answer a question for [words]. */
    protected abstract fun answers()

    protected open val words = "white fang"

    private fun hereInstead(chain: Interceptor.Chain): Response {
        val asked = chain.request()
        val here = server.server.url("/${asked.url.host}${asked.url.encodedPath}").newBuilder()
            .encodedQuery(asked.url.encodedQuery).build()
        return chain.proceed(asked.newBuilder().url(here).build()).newBuilder().request(asked).build()
    }

    protected fun recorded(name: String) = javaClass.getResource("/${library.id}/$name")!!.readText()

    protected fun find(text: String, language: String? = null, audio: Boolean? = null, limit: Int = 30) =
        runBlocking { library.find(text, language, audio, limit) }

    protected fun open(book: FoundBook): Opened = runBlocking { library.open(copy(book)) }

    private fun copy(book: FoundBook) =
        Copy(work = 1, source = library.id, key = book.key, format = book.files.first().format)

    @Test
    fun `it says who asks`() {
        val agents = mutableListOf<String?>()
        answers()
        server.answerWith { request ->
            agents += request.headers["User-Agent"]
            null
        }
        assertThat(find(words)).isNotEmpty()
        assertThat(agents.toSet()).containsExactly(FreeLibrary.AppName)
        val cover = runBlocking { library.cover(find(words).firstNotNullOf { it.cover }) } as Opened.There
        assertThat(cover.headers["User-Agent"]).isEqualTo(FreeLibrary.AppName)
    }

    @Test
    fun `a page instead of an answer, and no answer, are problems the reader is told of`() {
        server.answerWith { MockResponse(body = "<!DOCTYPE html><html><body>Hello</body></html>") }
        assertThrows(SourceProblem.OtherServer::class.java) { find(words) }
        server.server.close()
        assertThrows(SourceProblem.Unreachable::class.java) { find(words) }
    }

    @Test
    fun liveSite() = runBlocking<Unit> {
        val text = System.getenv("LIVE_${library.id.uppercase()}")
        assumeNotNull(text)
        // A test isn't the app, so it doesn't use its name.
        val real = library(
            OkHttpClient().newBuilder().addInterceptor(Signing()).addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", "EbookReader/1.0").build())
            }.build()
        )
        val found = real.find(text!!)
        found.forEach { println("  $it") }
        println("  Opens at ${real.open(copy(real.details(found.first())))}")
    }
}
