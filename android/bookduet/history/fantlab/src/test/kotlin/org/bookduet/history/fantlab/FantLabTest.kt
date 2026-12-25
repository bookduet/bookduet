package org.bookduet.history.fantlab

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.ProfileSite.Profile
import org.bookduet.sources.SourceProblem
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

/** The answers have the shape of the site's, with a made-up reader. */
class FantLabTest {

    private val answers = mutableMapOf<String, MockResponse>()
    private val asked = CopyOnWriteArrayList<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.target
                return answers[request.target] ?: MockResponse(code = 404)
            }
        }
        start()
    }

    /** The site itself is never asked. */
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        assertThat(chain.request().url.host).isEqualTo("api.fantlab.ru")
        val there = server.url(chain.request().url.encodedPath).newBuilder()
            .encodedQuery(chain.request().url.encodedQuery).build()
        chain.proceed(chain.request().newBuilder().url(there).build())
    }.build()
    private val site = FantLab(http)

    @After
    fun close() = server.close()

    private fun mark(title: String, author: String, mark: Int) =
        """{"mark":"$mark","mark_date":"2026-12-09 18:32:35","work_id":"1","work_author":"$author",""" +
            """"work_author_orig":"Roger Zelazny","work_name":"$title","work_name_orig":"Nine Princes in Amber",""" +
            """"work_year":1970,"work_type":"роман","work_type_id":1,"work_image":null}"""

    @Test
    fun `finds a reader by name or by the address of the page`() = runTest {
        answers["/userlogin?usersearch=reader"] = MockResponse(body = """{"user_id": 123}""")
        answers["/user/123"] = MockResponse(body = """{"user_id":"123","login":"reader","markcount":"248"}""")
        assertThat(site.find("reader")).isEqualTo(Profile("123", "reader", 248))
        assertThat(site.find("https://fantlab.ru/user123/markspage1")).isEqualTo(Profile("123", "reader", 248))
    }

    @Test
    fun `says when there is nobody of that name`() = runTest {
        answers["/userlogin?usersearch=nobody"] = MockResponse(body = """{"user_id": 0}""")
        assertThat(site.find("nobody")).isNull()
        assertThat(site.find("https://fantlab.ru/user9")).isNull()
    }

    @Test
    fun `reads every page of the ratings`() = runTest {
        val full = List(200) { mark("Книга $it", "Роджер Желязны", 8) }.joinToString(",")
        answers["/user/123/marks?page=1&sort=date"] = MockResponse(body = """{"total_count":201,"items":[$full]}""")
        answers["/user/123/marks?page=2&sort=date"] =
            MockResponse(
                body = """{"total_count":201,"items":[${mark("Девять принцев Амбера", "Роджер Желязны", 9)}]}"""
            )
        val soFar = mutableListOf<Int>()
        val books = site.read(Profile("123", "reader", 201)) { soFar += it }
        assertThat(books).hasSize(201)
        assertThat(books.last()).isEqualTo(
            FoundPast("Девять принцев Амбера", "Роджер Желязны", finished = true, stars = 4.5, kinds = listOf("роман"))
        )
        assertThat(soFar).containsExactly(200, 201).inOrder()
        assertThat(asked).hasSize(2)
    }

    @Test
    fun `a site that is down or changed is a problem, not a crash`() {
        answers["/user/1"] = MockResponse(code = 503)
        answers["/user/2"] = MockResponse(body = "<html>")
        listOf("1", "2").forEach {
            assertThrows(SourceProblem.Broken::class.java) { runBlocking { site.find("fantlab.ru/user$it") } }
        }
        server.close()
        assertThrows(SourceProblem.Unreachable::class.java) { runBlocking { site.find("fantlab.ru/user1") } }
    }
}
