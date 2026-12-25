package org.bookduet.source.audiobookshelf

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.bookduet.sources.Finish
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Back
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting
import org.bookduet.testing.KindTest
import org.junit.Assert.assertThrows
import org.junit.Test

class AudiobookshelfTest : KindTest() {

    override val kind by lazy { AudiobookshelfKind(http, database.connections(), secrets) }
    private val pride = "328d7305-644b-4fbb-93e0-e63c5239a44a"

    private fun answers() {
        server.answer("GET /books/status", recorded("status.json"))
        server.answer("POST /books/login", recorded("login.json"))
        server.answer("GET /books/api/libraries", recorded("libraries.json"))
        server.answer("GET /books/api/libraries/b18b58b8-b108-4c9c-8f3c-9b0ec4bbcf55/items", recorded("items.json"))
        server.answer("GET /books/api/items/$pride?expanded=1", recorded("item.json"))
        server.answer("GET /books/api/me", recorded("me.json"))
        server.answer("GET /books/api/me/progress/$pride", recorded("progress.json"))
    }

    @Test
    fun `it signs in with a password or a key`() {
        answers()
        assertThat(connect().secrets).containsExactly("access", "access-1", "refresh", "refresh-1")
        assertThat(connect(Way.ApiKey, key = "k").secrets).containsExactly("apiKey", "k")
        server.answer("POST /books/login", "Unauthorized", 401)
        assertThrows(SourceProblem.WrongLogin::class.java) { connect() }
        server.answer("POST /books/login", """{"user": {"username": "old", "token": "t"}}""")
        assertThat(connect().secrets).containsExactly("access", "t")
    }

    @Test
    fun `its books come with all that is known of them`() {
        answers()
        val (pride, guard) = open().all()
        assertThat(pride.title to pride.author).isEqualTo("Pride and Prejudice" to "Jane Austen")
        assertThat(pride.files.map { it.format }).containsExactly("epub", "audio").inOrder()
        assertThat(pride.cover).isEqualTo("$address/api/items/${pride.key}/cover")
        assertThat(guard.title to guard.author).isEqualTo("Белая гвардия" to "Михаил Булгаков")
        assertThat(guard.files.single().narrator).isEqualTo("Test Voice")
        assertThat(guard.minutes).isEqualTo(1)
        assertThat(guard.cover).isNull()
    }

    @Test
    fun `a series is read from its line`() {
        fun series(line: String) = Item("1", media = Media(ItemFacts(seriesName = line))).asFound("")
            .let { it.series to it.seriesNumber }
        assertThat(series("Discworld #2.5, Other #1")).isEqualTo("Discworld" to 2.5)
        assertThat(series("Discworld")).isEqualTo("Discworld" to null)
        assertThat(series("")).isEqualTo(null to null)
    }

    @Test
    fun `an audiobook opens as its files, and a podcast as its episodes`() = runBlocking<Unit> {
        answers()
        val source = open()
        val copy = Copy(work = 1, source = "s", key = pride, format = "audio")
        val parts = (source.open(copy) as Opened.Parts).parts
        assertThat(
            parts.map { it.title to it.millis }
        ).containsExactly("Part 1" to 20_000L, "Part 2" to 20_000L).inOrder()
        assertThat(
            (parts[0].from as Opened.There).address.toString()
        ).isEqualTo("$address/api/items/$pride/file/1670595")
        assertThat((source.open(copy.copy(format = "epub")) as Opened.There).address.encodedPath).endsWith("/ebook")
        server.answer(
            "GET /books/api/items/p",
            """{"media": {"episodes": [
                {"title": "Second", "publishedAt": 2, "audioFile": {"ino": "b", "duration": 2}},
                {"title": "First", "publishedAt": 1, "audioFile": {"ino": "a", "duration": 1.5}}]}}"""
        )
        val episodes = (source.open(copy.copy(key = "p")) as Opened.Parts).parts
        assertThat(
            episodes.map { it.title to it.millis }
        ).containsExactly("First" to 1_500L, "Second" to 2_000L).inOrder()
    }

    @Test
    fun `very many books come page by page, and nothing is no problem`() {
        answers()
        server.answerWith { request ->
            if ("/items?" !in request.target) return@answerWith null
            val page = request.url.queryParameter("page")!!.toInt()
            val size = request.url.queryParameter("limit")!!.toInt()
            val items = (page * size until minOf(155_000, (page + 1) * size)).joinToString(",") {
                """{"id": "$it", "media": {"metadata": {"title": "Книга $it", "authorName": "А"}, "numTracks": 1}}"""
            }
            MockResponse(200, headersOf(), """{"results": [$items], "total": 155000}""")
        }
        assertThat(open().all().distinctBy { it.key }).hasSize(155_000)
        server.answer("GET /books/api/libraries/b18b", """{"results": [], "total": 0}""")
        assertThat(open().all()).isEmpty()
    }

    @Test
    fun `a login that ran out is renewed, and the new one is kept`() = runBlocking<Unit> {
        answers()
        val source = open()
        server.answer("POST /books/auth/refresh", recorded("login.json").replace("-1", "-2"))
        server.answerWith { request ->
            MockResponse(401).takeIf {
                "/api/" in request.target && request.headers["Authorization"] != "Bearer access-2"
            }
        }
        assertThat(source.all()).hasSize(2)
        assertThat(secrets.of(Id)).containsExactly("access", "access-2", "refresh", "refresh-2")
        server.answer("POST /books/auth/refresh", "Unauthorized", 401)
        server.answer("GET /books/api", "Unauthorized", 401)
        assertThrows(SourceProblem.WrongLogin::class.java) { source.all() }
    }

    @Test
    fun `places in the text and in the audiobook go both ways`() = runBlocking<Unit> {
        answers()
        server.answer("PATCH /books/api/me/progress", "OK")
        val sync = open().sync!!
        val (audio, text) = sync.places(pride)
        assertThat(Triple(audio.kind, audio.at, audio.fraction)).isEqualTo(Triple(PlaceKind.Audio, "12500", 0.3125))
        assertThat(
            Triple(text.kind, text.at, text.fraction)
        ).isEqualTo(Triple(PlaceKind.Text, "epubcfi(/6/4!/4/2)", 0.25))
        assertThat(sync.places("unknown")).isEmpty()
        sync.send(pride, Place(1, "phone", PlaceKind.Audio, 0.5, "20000", seenAt = 9))
        assertThat(server.sent.last())
            .isEqualTo("""{"duration":40.0,"progress":0.5,"currentTime":20.0,"lastUpdate":9}""")
        sync.send(pride, Place(1, "phone", PlaceKind.Text, 0.5, "epubcfi(/6/2)", seenAt = 9))
        assertThat(server.sent.last())
            .isEqualTo("""{"ebookLocation":"epubcfi(/6/2)","ebookProgress":0.5,"lastUpdate":9}""")
        val asked = server.sent.size
        sync.send(pride, Place(1, "phone", PlaceKind.Text, 0.5, "", seenAt = 9))
        assertThat(server.sent).hasSize(asked)
    }

    @Test
    fun `a finished audiobook goes both ways, and keeps the reader's place`() = runBlocking<Unit> {
        answers()
        server.answer("PATCH /books/api/me/progress", "OK")
        val sync = open().sync!!
        assertThat(sync.finished(pride)).isNull()
        assertThat(sync.finished("unknown")).isNull()
        sync.send(pride, Finish(at = 7, saidAt = 9), null)
        assertThat(server.sent.last()).isEqualTo("""{"isFinished":true,"finishedAt":7}""")
        fun finishedAt(seconds: Double) = server.answer(
            "GET /books/api/me/progress/$pride",
            """{"duration": 40, "progress": 1, "currentTime": $seconds, "isFinished": true, "finishedAt": 7}"""
        )
        finishedAt(seconds = 20.0)
        assertThat(sync.finished(pride)).isEqualTo(Finish(7, 7))
        assertThat(sync.places(pride).single().fraction).isEqualTo(0.5)
        // The server forgets the place with this, so it is told again.
        sync.send(pride, Finish(at = null, saidAt = 9), null)
        assertThat(server.sent.takeLast(2)).containsExactly(
            """{"isFinished":false}""",
            """{"duration":40.0,"progress":0.5,"currentTime":20.0,"lastUpdate":9}"""
        ).inOrder()
        // At its end it would be finished again at once.
        finishedAt(seconds = 35.0)
        sync.send(pride, Finish(at = null, saidAt = 9), Place(1, "phone", PlaceKind.Audio, 0.25, "10000", seenAt = 8))
        assertThat(server.sent.last()).contains(""""currentTime":10.0""")
        sync.send(pride, Finish(at = null, saidAt = 9), null)
        assertThat(server.sent.last()).isEqualTo("""{"isFinished":false}""")
    }

    @Test
    fun `bookmarks and listening time go both ways`() = runBlocking<Unit> {
        answers()
        listOf("POST", "PATCH", "DELETE").forEach { server.answer("$it /books/api/me/item/$pride/bookmark", "{}") }
        server.answer("POST /books/api/session/local-all", "{}")
        val sync = open().sync!!
        val mark = sync.marks(pride).single().mark
        assertThat(Triple(mark.at, mark.text, mark.inAudio)).isEqualTo(Triple("10000", "Here", true))
        sync.send(pride, mark.copy(note = "There"))
        assertThat(server.asked.last()).startsWith("PATCH")
        sync.send(pride, mark.copy(at = "11999"))
        assertThat(server.asked.last()).startsWith("POST")
        assertThat(server.sent.last()).isEqualTo("""{"time":11.0,"title":"Here"}""")
        sync.send(pride, mark.copy(deleted = true))
        assertThat(server.asked.last()).isEqualTo("DELETE /books/api/me/item/$pride/bookmark/10")
        val before = server.asked.size
        sync.send(pride, mark.copy(kind = MarkKind.Highlight, inAudio = false))
        sync.send(pride, Sitting("s", 1, PlaceKind.Text, 1, 2, 1))
        assertThat(server.asked).hasSize(before)
        sync.send(pride, Sitting("s", 1, PlaceKind.Audio, 1_798_146_300_000, 1_798_146_900_000, 540_000))
        assertThat(
            server.sent.last()
        ).contains(""""timeListening":540,"startedAt":1798146300000,"updatedAt":1798146900000""")
        assertThat(server.sent.last()).contains(""""currentTime":12.5""")
        assertThat(server.sent.last()).contains(""""dayOfWeek":"Thursday"""")
    }

    @Test
    fun `it signs in with the browser`() = runBlocking<Unit> {
        answers()
        server.answerWith { request ->
            when {
                "/auth/openid/callback" in request.target -> MockResponse(200, headersOf(), recorded("login.json"))
                "/auth/openid" !in request.target -> null
                "bookduet" in request.target -> MockResponse(400)
                else -> MockResponse(
                    302,
                    headersOf(
                        "Location",
                        "https://id.example/auth?x=1",
                        "Set-Cookie",
                        "sid=1; Path=/",
                        "Set-Cookie",
                        "method=openid"
                    )
                )
            }
        }
        val browse = kind.browse(Answers(Way.Browser, address))
        assertThat(browse.page).isEqualTo("https://id.example/auth?x=1")
        val state = "http://x${server.asked.last().removePrefix("GET ")}".toHttpUrl().queryParameter("state")
        val back = Back("audiobookshelf://oauth?code=c%2B1&state=$state", browse.kept)
        val connection = kind.connect(Answers(Way.Browser, address, back = back))
        assertThat(connection.secrets).containsKey("refresh")
        val asked = "http://x${server.asked.last().removePrefix("GET ")}".toHttpUrl()
        assertThat(asked.queryParameter("code")).isEqualTo("c+1")
        assertThat(asked.queryParameter("code_verifier")).isNotEmpty()
        assertThrows(SourceProblem.WrongLogin::class.java) {
            val other = Back("audiobookshelf://oauth?code=c&state=other", browse.kept)
            runBlocking { kind.connect(Answers(Way.Browser, address, back = other)) }
        }
    }
}
