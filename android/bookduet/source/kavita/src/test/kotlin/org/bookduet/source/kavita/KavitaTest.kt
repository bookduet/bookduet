package org.bookduet.source.kavita

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import org.bookduet.sources.Finish
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.testing.KindTest
import org.junit.Assert.assertThrows
import org.junit.Test

class KavitaTest : KindTest() {

    override val kind by lazy { KavitaKind(http, database.connections()) }

    private fun answers() {
        listOf(
            "Account" to "account",
            "Library/libraries" to "libraries",
            "Series/series-detail?seriesId=1" to "series1",
            "Series/series-detail?seriesId=2" to "series2",
            "Reader/chapter-info" to "info",
            "Reader/get-progress" to "progress"
        ).forEach { (path, name) -> server.answer("GET /books/api/$path", recorded("$name.json")) }
        server.answer("POST /books/api/Account/login", recorded("login.json"))
        server.answerWith { request ->
            if ("Series/all-v2" !in request.target) return@answerWith null
            val library = if (""""value":"2"""" in request.body!!.utf8()) 2 else 1
            MockResponse(200, headersOf("Pagination", """{"totalItems":1}"""), recorded("all$library.json"))
        }
        server.answerWith {
            MockResponse(401).takeIf { r ->
                "/Account/login" !in it.target &&
                    it.headers["x-api-key"] != "key-1"
            }
        }
        server.answer("GET /books/api/Health", "Ok")
    }

    @Test
    fun `it signs in with a password or a key, and keeps the key`() {
        answers()
        assertThat(connect().secrets).containsExactly("apiKey", "key-1")
        assertThat(connect(Way.ApiKey, key = "key-1").user).isEqualTo("reader")
        assertThrows(SourceProblem.WrongLogin::class.java) { connect(Way.ApiKey, key = "wrong") }
        server.answer("POST /books/api/Account/login", "Your credentials are not correct", 401)
        assertThrows(SourceProblem.WrongLogin::class.java) { connect() }
        assertThat(runBlocking { kind.isAt(address) }).isTrue()
    }

    @Test
    fun `its books come with all that is known of them`() = runBlocking<Unit> {
        answers()
        val source = open()
        val (guard, tiny) = source.all()
        assertThat(guard.title to guard.author).isEqualTo("Белая гвардия" to "Михаил Булгаков")
        assertThat(guard.series).isNull()
        assertThat(Triple(guard.language, guard.year, guard.about)).isEqualTo(Triple("ru", 1925, "Киев, 1918."))
        assertThat(guard.files.single().let { it.format to it.bytes }).isEqualTo("epub" to 149_500L)
        assertThat(tiny.title).isEqualTo("Tiny")
        assertThat(tiny.pages).isEqualTo(5)
        assertThat(tiny.files.single().format).isEqualTo("cbz")
        val opened = source.open(Copy(work = 1, source = "s", key = "1", format = "epub")) as Opened.There
        assertThat(opened.address.toString()).isEqualTo("$address/api/Download/chapter?chapterId=1")
    }

    @Test
    fun `the parts of a series are told apart`() {
        fun chapter(id: Int, number: Double = -100_000.0, title: String = "") = Chapter(id, title, minNumber = number)
        val detail = SeriesDetail(
            volumes = listOf(Volume("Volume 1", 1.0, listOf(chapter(1))), Volume("", 100_000.0, listOf(chapter(4)))),
            chapters = listOf(chapter(2, 2.5, "Chapter 2.5")),
            specials = listOf(Chapter(4, titleName = "Christmas", minNumber = -100_000.0)),
            storylineChapters = listOf(chapter(2, 2.5, "Chapter 2.5"))
        )
        val books = detail.asFound(Series(1, "Тест")) { "" }
        assertThat(books.map { it.title }).containsExactly("Тест, Volume 1", "Тест", "Тест, Chapter 2.5").inOrder()
        assertThat(books.map { it.seriesNumber }).containsExactly(1.0, null, 2.5).inOrder()
        assertThat(books.map { it.series }.toSet()).containsExactly("Тест")
    }

    @Test
    fun `very many books come page by page, and nothing is no problem`() {
        answers()
        server.answer("GET /books/api/Library/libraries", """[{"id": 1, "name": "Книги"}]""")
        server.answerWith { request ->
            if ("Series/all-v2" !in request.target) return@answerWith null
            val page = request.url.queryParameter("PageNumber")!!.toInt()
            val size = request.url.queryParameter("PageSize")!!.toInt()
            val some = (
                (page - 1) * size until minOf(
                    1_550,
                    page * size
                )
                ).joinToString(",") { """{"id": $it, "name": "Т"}""" }
            MockResponse(200, headersOf("Pagination", """{"totalItems":1550}"""), "[$some]")
        }
        server.answerWith { request ->
            val series = request.url.queryParameter("seriesId")?.toInt() ?: return@answerWith null
            val chapters = (0..<100).joinToString(",") { """{"id": ${series * 100 + it}, "titleName": "Книга"}""" }
            MockResponse(200, headersOf(), """{"chapters": [$chapters]}""")
        }
        assertThat(open().all().distinctBy { it.key }).hasSize(155_000)
        server.answer("GET /books/api/Library/libraries", "[]")
        assertThat(open().all()).isEmpty()
    }

    @Test
    fun `places go both ways`() = runBlocking<Unit> {
        answers()
        server.answer("POST /books/api/Reader/progress", "")
        val sync = open().sync!!
        val place = sync.places("1").single()
        assertThat(place.fraction).isEqualTo(0.5)
        assertThat(place.page).isNull()
        sync.send("1", Place(1, "phone", PlaceKind.Text, 0.6, "epubcfi(/6/2)", seenAt = 9))
        assertThat(server.sent.last())
            .isEqualTo("""{"volumeId":1,"chapterId":1,"pageNum":1,"seriesId":1,"libraryId":1}""")
        val never = """{"chapterId": 1, "pageNum": 0, "lastModifiedUtc": "0001-01-01T00:00:00"}"""
        server.answer("GET /books/api/Reader/get-progress", never)
        assertThat(sync.places("1")).isEmpty()
        assertThat(sync.finished("1")).isNull()
    }

    @Test
    fun `a finished book goes both ways`() = runBlocking<Unit> {
        answers()
        server.answer("POST /books/api/Reader/progress", "")
        val sync = open().sync!!
        fun isAt(page: Int) = server.answer(
            "GET /books/api/Reader/get-progress",
            """{"chapterId": 1, "pageNum": $page, "lastModifiedUtc": "2026-12-24T21:05:00"}"""
        )
        isAt(page = 1)
        assertThat(sync.finished("1")).isNull()
        sync.send("1", Finish(at = 7, saidAt = 9), null)
        assertThat(server.sent.last()).contains(""""pageNum":2,""")
        val sent = server.sent.size
        val again = Place(1, "phone", PlaceKind.Text, 0.6, "epubcfi(/6/2)", seenAt = 9)
        sync.send("1", Finish(at = null, saidAt = 9), again)
        assertThat(server.sent).hasSize(sent)
        isAt(page = 2)
        assertThat(sync.finished("1")).isEqualTo(Finish(1_798_146_300_000, 1_798_146_300_000))
        sync.send("1", Finish(at = null, saidAt = 9), again)
        assertThat(server.sent.last()).contains(""""pageNum":1,""")
        sync.send("1", Finish(at = null, saidAt = 9), null)
        assertThat(server.sent.last()).contains(""""pageNum":0,""")
    }
}
