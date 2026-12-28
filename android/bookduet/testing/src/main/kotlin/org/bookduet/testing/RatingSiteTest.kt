// These are tests, though they are in no folder of tests.
@file:Suppress("FunctionNaming")

package org.bookduet.testing

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import org.bookduet.ratings.Rated
import org.bookduet.ratings.RatingSite
import org.bookduet.ratings.Scale
import org.bookduet.server.BookName
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.Signing
import org.bookduet.sources.SourceProblem
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What every site with ratings must do. [liveSite] tries the real one, when LIVE_<ID> has a title and an author with
 * "/" between them.
 */
@RunWith(RobolectricTestRunner::class)
abstract class RatingSiteTest {

    @get:Rule
    val server = Recorded()

    /** The site, asking through [http]. */
    protected abstract fun site(http: OkHttpClient): RatingSite

    /** Lets the site know no book. */
    protected abstract fun knowsNothing()

    protected fun find(title: String, author: String, isbn: String? = null): Rated? =
        runBlocking { site(server.http).find(BookName(title, author, isbn)) }

    @Test
    fun `it says who asks`() {
        knowsNothing()
        val agents = mutableListOf<String?>()
        server.answerWith { request ->
            agents += request.headers["User-Agent"]
            null
        }
        assertThat(find("Emma", "Jane Austen")).isNull()
        assertThat(agents.toSet()).containsExactly(FreeLibrary.AppName)
    }

    @Test
    fun `a page instead of an answer, and no answer, are problems and no lack of ratings`() {
        server.answerWith { MockResponse(body = "<!DOCTYPE html><html><body>Hello</body></html>") }
        assertThrows(SourceProblem::class.java) { find("Emma", "Jane Austen") }
        server.server.close()
        assertThrows(SourceProblem.Unreachable::class.java) { find("Emma", "Jane Austen") }
    }

    @Test
    fun `it is measured as our server does`() {
        val site = site(server.http)
        val scales = JSONObject(RatingSiteTest::class.java.getResource("/score.json")!!.readText())
        val there = scales.getJSONObject("scales").getJSONObject(site.id)
        assertThat(site.outOf).isEqualTo(there.getInt("outOf"))
        val (usual, apart, voters) = listOf("usual", "apart", "voters").map(there::getDouble)
        assertThat(site.scale)
            .isEqualTo(Scale(usual, apart, voters, there.getDouble("floor"), there.getDouble("trust")))
    }

    @Test
    fun liveSite() = runBlocking<Unit> {
        val book = System.getenv("LIVE_${site(server.http).id.uppercase()}")
        assumeNotNull(book)
        val (title, author) = book!!.split('/')
        val real = site(OkHttpClient().newBuilder().addInterceptor(Signing()).build())
        println("  ${real.find(BookName(title, author))}")
    }
}
