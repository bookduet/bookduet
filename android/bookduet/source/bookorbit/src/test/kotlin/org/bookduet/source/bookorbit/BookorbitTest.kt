package org.bookduet.source.bookorbit

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.bookduet.sources.Facts
import org.bookduet.sources.Finish
import org.bookduet.sources.Ahead
import org.bookduet.sources.Corrections
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Back
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Sitting
import org.bookduet.testing.KindTest
import org.junit.Assert.assertThrows
import org.junit.Test

private const val LearningVoices = """{"voices":[],"learns":true}"""
private val Evening = Narration.Placed("Вечер.", listOf("День.", "Вечер."), 1, "Ночь.")
private const val EveningInBook =
    """{"text":"Вечер.","book":"book","paragraph":["День.","Вечер."],"at":1,"next":"Ночь."}"""

class BookorbitTest : KindTest() {

    override val kind by lazy { BookorbitKind(http, database.connections(), secrets) }

    private fun answers() {
        listOf(
            "auth/login-options" to "options",
            "libraries" to "libraries",
            "books/1" to "book1",
            "books/5" to "book5",
            "audiobooks/5/manifest" to "manifest",
            "audiobooks/5/playback-state" to "playback",
            "reading-progress" to "progress",
            "books/5/bookmarks" to "bookmarks",
            "audiobooks/5/bookmarks" to "audioBookmarks",
            "books/5/annotations" to "annotations",
            "tts/voices" to "voices"
        ).forEach { (path, name) -> server.answer("GET /books/api/v1/$path", recorded("$name.json")) }
        server.answer("POST /books/api/v1/libraries/1/books", recorded("library1.json"))
        server.answer("POST /books/api/v1/libraries/3/books", recorded("library3.json"))
        listOf("PUT", "PATCH", "DELETE").forEach { server.answer("$it /books/api/v1/", "{}") }
        server.answer("POST /books/api/v1/books", "{}")
        server.answer("POST /books/api/v1/audiobooks", "{}")
        server.answerWith { request ->
            val login = request.headers["Authorization"]
            MockResponse(401).takeIf {
                "/auth/" !in request.target &&
                    login !in listOf("Bearer access-1", "Bearer access-2")
            }
        }
        server.answer("GET /books/api/v1/server-identity", recorded("identity.json"))
        server.answer("POST /books/api/v1/auth/login", recorded("login.json"))
    }

    @Test
    fun `it signs in and stays signed in`() = runBlocking<Unit> {
        answers()
        val connection = connect()
        assertThat(connection.user).isEqualTo("reader")
        assertThat(connection.secrets).containsExactly("access", "access-1", "refresh", "refresh-1")
        assertThat(server.sentTo("auth/login").last()).contains(""""clientKind":"native"""")
        assertThat(kind.isAt(address)).isTrue()

        val source = open()
        server.answerWith { r -> MockResponse(401).takeIf { r.headers["Authorization"] == "Bearer access-1" } }
        server.answer("POST /books/api/v1/auth/refresh", """{"accessToken":"access-2","refreshToken":"refresh-2"}""")
        assertThat(source.libraries!!.all().map { it.name }).containsExactly("Books", "Read and listen").inOrder()
        assertThat(secrets.of(Id)).containsExactly("access", "access-2", "refresh", "refresh-2")
        server.answer("POST /books/api/v1/auth/login", """{"message":"Invalid credentials"}""", 401)
        assertThrows(SourceProblem.WrongLogin::class.java) { connect() }
    }

    @Test
    fun `with nothing typed it is the login that is wrong, not the server`() {
        answers()
        // It refuses these before it looks at them.
        server.answer("POST /books/api/v1/auth/login", """{"message":["username should not be empty"]}""", 400)
        assertThrows(SourceProblem.WrongLogin::class.java) { connect(user = "") }
        assertThrows(SourceProblem.WrongLogin::class.java) { connect(key = "") }
    }

    @Test
    fun `it signs in with the browser`() = runBlocking<Unit> {
        answers()
        val asked = Answers(Way.Browser, address)
        assertThrows(SourceProblem.NoPage::class.java) { runBlocking { kind.browse(asked) } }
        val provider = """{"slug":"home","displayName":"Home","enabled":true,"clientId":"books","scopes":"openid"}"""
        server.answer("GET /books/api/v1/auth/login-options", """{"oidcProviders":[$provider]}""")
        val endpoint = "https://id.example/sign-in"
        server.answer(
            "POST /books/api/v1/auth/oidc/home/state",
            """{"state":"state-1","authorizationEndpoint":"$endpoint"}"""
        )
        val browse = kind.browse(asked)
        assertThat(
            browse.page
        ).startsWith("$endpoint?response_type=code&client_id=books&redirect_uri=bookorbit%3A%2F%2F")
        server.answer("POST /books/api/v1/auth/oidc/callback", recorded("login.json"))
        fun back(state: String) = Back("bookorbit://oauth2-callback?code=c%201&state=$state", browse.kept)
        assertThrows(SourceProblem.WrongLogin::class.java) {
            runBlocking { kind.connect(asked.copy(back = back("another"))) }
        }
        assertThat(kind.connect(asked.copy(back = back("state-1"))).user).isEqualTo("reader")
        assertThat(server.sentTo("oidc/callback").single())
            .contains(""""code":"c 1","codeVerifier":"${browse.kept["verifier"]}"""")
    }

    @Test
    fun `its books come with all that is known of them`() = runBlocking<Unit> {
        answers()
        val source = open()
        val (guard, pride) = source.all()
        assertThat(guard.title to guard.author).isEqualTo("Белая гвардия" to "Михаил Булгаков")
        assertThat(guard.series to guard.seriesNumber).isEqualTo("Булгаков" to 2.0)
        assertThat(Triple(guard.language, guard.year, guard.about)).isEqualTo(Triple("ru", 1925, "Киев, 1918."))
        assertThat(guard.genres).containsExactly("Классика", "Роман").inOrder()
        assertThat(guard.cover).startsWith("$address/api/v1/books/1/cover?t=ebook")
        assertThat(pride.files.map { it.format to it.bytes }).containsExactly("epub" to 31_599L, "mp3" to 321_152L)
        assertThat(pride.isbn).isEqualTo("9780141439518")

        val text = source.open(Copy(work = 1, source = Id, key = "5", format = "epub")) as Opened.There
        assertThat("${text.address}").isEqualTo("$address/api/v1/books/files/7/download")
        val parts = (source.open(Copy(work = 1, source = Id, key = "5", format = "mp3")) as Opened.Parts).parts
        assertThat(parts.map { it.title to it.millis }).containsExactly("01" to 20_000L, "02" to 20_000L).inOrder()
        assertThat("${(parts[0].from as Opened.There).address}").contains("/audiobooks/5/assets/aud_39cda0f4")
        assertThat("${(source as Bookorbit).advice().first}").isEqualTo("$address/api/v1/bookduet")
    }

    @Test
    fun `only what changed is asked again`() = runBlocking<Unit> {
        answers()
        val source = open()
        val before = source.changes!!.state()
        assertThat(source.changes!!.state()).isEqualTo(before)
        server.answer(
            "POST /books/api/v1/libraries/1/books",
            recorded("library1.json").replace("2026-12-25T10:59:48.294Z", "2026-12-25T12:00:00.000Z")
        )
        assertThat(source.changes!!.state()).isNotEqualTo(before)
        val changed = source.changes!!.since(before)!!
        assertThat(changed.books.toList().flatten().map { it.key }).contains("1")
        assertThat(changed.keys).containsExactly("1", "5")
    }

    @Test
    fun `what is new in a very large library shows before its list is read to the end`() = runBlocking<Unit> {
        answers()
        server.answer(
            "GET /books/api/v1/libraries",
            """[{"id":1,"name":"Books","bookCount":155000},{"id":3,"name":"New","bookCount":1}]"""
        )
        server.answerWith { request ->
            val library = Regex("libraries/(\\d)/books").find(request.target)?.groupValues?.get(1)
                ?: return@answerWith null
            val page = Regex(""""page":(\d+)""").find(request.body!!.utf8())!!.groupValues[1].toInt()
            val items = List(if (library == "1") 200 else 1) {
                val day = if (page == 0 && it < 2) "26" else "24"
                """{"id":1${library}0${page * 200 + it},"title":"Книга","updatedAt":"2026-12-${day}T10:00:00.000Z"}"""
            }
            // The phone loses its connection on the way.
            if (page > 9) return@answerWith MockResponse(502)
            MockResponse(200, body = """{"items":[${items.joinToString(",")}],"total":${items.size * 775}}""")
        }
        val changed = open().changes!!.since("${Facts.millis("2026-12-25T10:00:00.000Z")}\n1 155000\n3 1")!!
        val shown = mutableListOf<String>()
        val problem = runCatching { changed.books.collect { some -> shown += some.map { it.key } } }.exceptionOrNull()
        assertThat(shown).containsExactly("1100", "1101", "1300").inOrder()
        assertThat(problem).isInstanceOf(SourceProblem.Unreachable::class.java)
    }

    @Test
    fun `a very large library comes page by page without asking for each book`() = runBlocking<Unit> {
        answers()
        server.answer("GET /books/api/v1/libraries", """[{"id":1,"name":"Books","bookCount":155000}]""")
        server.answerWith { request ->
            if ("libraries/1/books" !in request.target) return@answerWith null
            val page = Regex(""""page":(\d+)""").find(request.body!!.utf8())!!.groupValues[1].toInt()
            val items = (0 until 200).joinToString(",") {
                """{"id":${page * 200 + it},"title":"Книга","updatedAt":"2026-12-25T10:59:48.294Z"}"""
            }
            MockResponse(200, body = """{"items":[$items],"total":155000}""")
        }
        var books = 0
        open().books().collect { books += it.size }
        assertThat(books).isEqualTo(155_000)
        assertThat(server.asked.none { "/books/api/v1/books/" in it }).isTrue()
    }

    @Test
    fun `places go both ways`() = runBlocking<Unit> {
        answers()
        val sync = open().sync!!
        val (text, audio) = sync.places("5")
        assertThat(text.fraction to text.at).isEqualTo(0.41 to "epubcfi(/6/4!/4/2)")
        assertThat(text.page).isEqualTo(3)
        assertThat(audio.fraction to audio.at).isEqualTo(0.625 to "25000")

        sync.send("5", Place(1, "this", PlaceKind.Text, 0.5, "epubcfi(/6/2)", seenAt = 0))
        assertThat(server.sentTo("reading-progress").last()).isEqualTo(
            """{"writes":[{"fileId":7,"percentage":50.0,"editedAt":"1970-01-01T00:00:00Z",""" +
                """"text":{"cfi":"epubcfi(/6/2)"},"kind":"text"}]}"""
        )
        sync.send("5", Place(1, "this", PlaceKind.Audio, 0.5, "21000", seenAt = 0))
        assertThat(server.sentTo("playback-state").last()).contains(""""positionMs":1000,""")
        assertThat(server.sentTo("playback-state").last()).contains(""""baseRevision":1,""")
        sync.send("5", Sitting("s", 1, PlaceKind.Audio, 0, 60_000, 30_000))
        assertThat(server.sentTo("files/5/sessions").last()).contains(""""durationSeconds":30,"sessionType":"listen"""")
    }

    @Test
    fun `a finished book goes both ways`() = runBlocking<Unit> {
        answers()
        val sync = open().sync!!
        assertThat(sync.finished("5")).isNull()
        assertThat(sync.finished("1")).isNull()
        fun says(status: String, finished: String) = server.answer(
            "GET /books/api/v1/books/5",
            """{"readStatus": {"status": "$status", "finishedAt": $finished, "updatedAt": "2026-12-24T21:05:00Z"}}"""
        )
        val said = Facts.millis("2026-12-24T21:05:00Z")!!
        // The server knows only the day.
        says("read", """"2026-12-20T00:00:00.000Z"""")
        assertThat(sync.finished("5")).isEqualTo(Finish(Facts.millis("2026-12-20T12:00:00Z")!!, said))
        says("read", "null")
        assertThat(sync.finished("5")).isEqualTo(Finish(said, said))
        says("rereading", "null")
        assertThat(sync.finished("5")).isNull()

        sync.send("5", Finish(at = said, saidAt = said), null)
        assertThat(server.sentTo("books/5/status").last())
            .isEqualTo("""{"status":"read","finishedAt":"2026-12-24T21:05:00Z"}""")
        sync.send("5", Finish(at = null, saidAt = said), null)
        assertThat(server.sentTo("books/5/status").last()).isEqualTo("""{"status":"reading"}""")
    }

    @Test
    fun `it says whether the text and the recording go together`() = runBlocking<Unit> {
        answers()
        val sync = open().sync!!
        fun says(state: String) = server.answer("GET /books/api/v1/books/5/read-aloud-sync", """{"state":"$state"}""")
        says("enabled")
        assertThat(sync.together("5")).isTrue()
        says("unavailable")
        assertThat(sync.together("5")).isFalse()
        assertThat(sync.together("6")).isFalse()
    }

    @Test
    fun `marks go both ways`() = runBlocking<Unit> {
        answers()
        val sync = open().sync!!
        val (highlight, bookmark, inAudio) = sync.marks("5").map { it.mark }
        assertThat(highlight.text to highlight.kind).isEqualTo("Hello" to MarkKind.Highlight)
        assertThat(bookmark.text to bookmark.kind).isEqualTo("Here" to MarkKind.Bookmark)
        assertThat(inAudio.at to inAudio.note).isEqualTo("23000" to "n")

        val new = Mark(
            "m",
            1,
            MarkKind.Highlight,
            at = "epubcfi(/6/8)",
            fraction = 0.5,
            text = "Слово",
            colour = 2,
            madeAt = 0
        )
        sync.send("5", new)
        assertThat(server.sentTo("annotations").last())
            .isEqualTo("""{"cfi":"epubcfi(/6/8)","text":"Слово","color":"#38BDF8"}""")
        sync.send("5", new.copy(at = highlight.at, note = "Мысль"))
        assertThat(server.asked.last()).startsWith("PATCH /books/api/v1/books/5/annotations/1")
        sync.send("5", bookmark.copy(deleted = true))
        assertThat(server.asked.last()).startsWith("DELETE /books/api/v1/books/5/bookmarks/1")
        sync.send("5", inAudio.copy(deleted = true))
        assertThat(server.asked.last()).startsWith("DELETE /books/api/v1/audiobooks/5/bookmarks/33333333")
        sync.send("5", inAudio.copy(id = "mine", at = "5000"))
        assertThat(server.sentTo("audiobooks/5/bookmarks").last()).contains(""""positionMs":5000,"title":"Там"""")
    }

    @Test
    fun `it says a sentence with its own voices and with those that its owner added`() = runBlocking<Unit> {
        answers()
        fun voice(id: String, language: String) =
            """{"id":"$id","name":"${id.uppercase()}","language":"$language","about":"Calm"}"""
        server.answer(
            "GET /books/api/v1/bookduet/voices",
            """{"voices":[${voice("dmitry", "ru")},${voice("arthur", "en")}],"learns":true,"joins":true}"""
        )
        server.answer("POST /books/api/v1/bookduet/voices/dmitry/say", "his")
        server.answer("POST /books/api/v1/tts/synthesize", "hers")
        val narration = open().narration!!
        val (own, added) = narration.voices("ru")
        assertThat(own.name to own.about).isEqualTo("DMITRY" to "Calm")
        assertThat(added.name to added.about).isEqualTo("Irina" to "Piper")
        assertThat("${(own.sample as Opened.There).address}").endsWith("/books/api/v1/bookduet/voices/dmitry/sample")
        assertThat(narration.say(Evening, own.id, "book").decodeToString()).isEqualTo("his")
        assertThat(server.sentTo("dmitry/say").single()).isEqualTo(EveningInBook)
        assertThat(narration.say(Evening, added.id, "book").decodeToString()).isEqualTo("hers")
        assertThat(server.sentTo("synthesize").single()).contains(""""voiceId":"ru-irina","providerId":"2"""")
    }

    @Test
    fun `a server without voices of ours, or that lets this reader use none, has no voice`() = runBlocking<Unit> {
        answers()
        assertThat(open().narration!!.voices("ru").map { it.name }).containsExactly("Irina")
        server.answer("GET /books/api/v1/tts/voices", """{"message":"Forbidden"}""", 403)
        assertThat(open().narration!!.voices("ru")).isEmpty()
        // Our voices are only silent, and not gone.
        server.answer("GET /books/api/v1/bookduet/voices", "{}", 503)
        assertThrows(SourceProblem.Unreachable::class.java) { runBlocking { open().narration!!.voices("ru") } }
    }

    @Test
    fun `its own voices read whole books ahead`() = runBlocking<Unit> {
        answers()
        server.answer("GET /books/api/v1/bookduet/voices", """{"voices":[],"learns":true,"joins":true}""")
        val narration = open().narration!!
        assertThat(narration.ahead("2:ru-irina")).isNull()
        val ahead = narration.ahead("dmitry")!!
        assertThrows(SourceProblem.NotFound::class.java) { runBlocking { ahead.of("k1") } }

        server.answer("PUT /books/api/v1/bookduet/made/k1", "", 204)
        val chapters = listOf(Ahead.Chapter("Один", listOf("Раз.", "Два."), listOf(2)))
        ahead.make("k1", Ahead.Book("book", "Вечер", "Кто-то", chapters), true)
        assertThat(server.sentTo("made/k1").single()).isEqualTo(
            """{"title":"Вечер","author":"Кто-то","voice":"dmitry","atNight":true,""" +
                """"chapters":[{"sentences":["Раз.","Два."],"title":"Один","paragraphs":[2]}],"book":"book"}"""
        )
        fun book(key: String, state: String, made: Int) =
            """{"key":"$key","title":"","author":"","voice":"dmitry","atNight":true,"state":"$state",""" +
                """"chapters":[{"sentences":2,"made":2},{"sentences":4,"made":$made}]}"""
        server.answer(
            "GET /books/api/v1/bookduet/made",
            """{"books":[${book("k0", "Ready", 4)},${book("k1", "Making", 1)}]}"""
        )
        assertThat(ahead.of("k1")).isEqualTo(Ahead.Progress(Ahead.State.Making, listOf(1.0, 0.25), atNight = true))
        assertThat(ahead.of("k2")).isNull()
        server.answer("POST /books/api/v1/bookduet/made/k1/stop", "", 204)
        ahead.stop("k1")
        assertThat(server.sentTo("made/k1/stop")).hasSize(1)
    }

    @Test
    fun `one from before it learnt words isn't told what it would refuse`() = runBlocking<Unit> {
        answers()
        server.answer("GET /books/api/v1/bookduet/voices", """{"voices":[]}""")
        server.answer("POST /books/api/v1/bookduet/voices/dmitry/say", "his")
        server.answer("PUT /books/api/v1/bookduet/made/k1", "", 204)
        val narration = open().narration!!
        assertThat(narration.corrections("dmitry")).isNull()
        narration.say(Evening, "dmitry", "book")
        assertThat(server.sentTo("dmitry/say").single()).isEqualTo("""{"text":"Вечер."}""")
        narration.ahead("dmitry")!!.make("k1", Ahead.Book("book", "Вечер", "Кто-то", emptyList()), true)
        assertThat(server.sentTo("made/k1").single()).doesNotContain("book")
        // As soon as its voices are looked at again, a new one is known. This one doesn't read paragraphs.
        server.answer("GET /books/api/v1/bookduet/voices", LearningVoices)
        narration.voices("ru")
        assertThat(narration.corrections("dmitry")).isNotNull()
        narration.say(Evening, "dmitry", "book")
        assertThat(server.sentTo("dmitry/say").last()).isEqualTo("""{"text":"Вечер.","book":"book"}""")
        val chapters = listOf(Ahead.Chapter("Один", listOf("Раз.", "Два."), listOf(2)))
        narration.ahead("dmitry")!!.make("k1", Ahead.Book("book", "Вечер", "Кто-то", chapters), true)
        assertThat(server.sentTo("made/k1").last()).contains(""""title":"Один"}],"book":"book"}""")
    }

    @Test
    fun `what the server has made is heard also while its voices are silent, and before they were looked at`() =
        runBlocking<Unit> {
            answers()
            val say = "POST /books/api/v1/bookduet/voices/dmitry/say"
            server.answer("GET /books/api/v1/bookduet/voices", "{}", 503)
            server.answer(say, "his")
            assertThat(open().narration!!.say(Evening, "dmitry", "book").decodeToString()).isEqualTo("his")

            // One that doesn't know what a paragraph is for is asked without it from then on.
            server.answerWith { asked ->
                MockResponse(400, body = "{}").takeIf { "paragraph\":" in asked.body?.utf8().orEmpty() }
            }
            val older = open().narration!!
            repeat(2) { assertThat(older.say(Evening, "dmitry", "book").decodeToString()).isEqualTo("his") }

            // And so is one that doesn't know what the name of a book is for.
            server.answerWith { asked ->
                MockResponse(400, body = "{}").takeIf { "book\":" in asked.body?.utf8().orEmpty() }
            }
            val old = open().narration!!
            repeat(2) { assertThat(old.say(Evening, "dmitry", "book").decodeToString()).isEqualTo("his") }
            assertThat(server.sentTo("dmitry/say")).containsExactly(
                EveningInBook,
                EveningInBook,
                """{"text":"Вечер.","book":"book"}""",
                """{"text":"Вечер.","book":"book"}""",
                EveningInBook,
                """{"text":"Вечер.","book":"book"}""",
                """{"text":"Вечер."}""",
                """{"text":"Вечер."}"""
            ).inOrder()

            // What it refuses for another reason isn't asked again.
            server.answer(say, "{}", 500)
            assertThrows(SourceProblem.Broken::class.java) {
                runBlocking { open().narration!!.say(Evening, "dmitry", "book") }
            }
            assertThat(server.sentTo("dmitry/say")).hasSize(9)
        }

    @Test
    fun `its own voices learn to say a word otherwise`() = runBlocking<Unit> {
        answers()
        server.answer("GET /books/api/v1/bookduet/voices", LearningVoices)
        val narration = open().narration!!
        assertThat(narration.corrections("2:ru-irina")).isNull()
        val words = narration.corrections("dmitry")!!
        val asked = "POST /books/api/v1/bookduet/voices/dmitry/readings"
        server.answer(asked, """{"now":"Белеве","readings":["Белёве"]}""")
        assertThat(words.readings("Белеве", "lady")).isEqualTo(Corrections.Readings("Белеве", listOf("Белёве")))

        server.answer("POST /books/api/v1/bookduet/voices/dmitry/say", "his")
        assertThat(words.hear("В Белеве.", "Белеве", "Белёве", "lady").decodeToString()).isEqualTo("his")
        assertThat(server.sentTo("dmitry/say").single())
            .isEqualTo("""{"text":"В Белеве.","book":"lady","tried":{"word":"Белеве","said":"Белёве"}}""")

        server.answer("PUT /books/api/v1/bookduet/voices/corrections", "", 204)
        words.correct("Белеве", "Белёве", Corrections.Book("lady", "Дама с собачкой"))
        words.correct("Белеве", "Белёве", null)
        assertThat(server.sentTo("voices/corrections")).containsExactly(
            """{"word":"Белеве","said":"Белёве","book":"lady","title":"Дама с собачкой"}""",
            """{"word":"Белеве","said":"Белёве"}"""
        ).inOrder()
    }

    override suspend fun liveSync(source: Source, books: List<FoundBook>) {
        super.liveSync(source, books)
        val sync = source.sync!!
        val book = books.first { it.files.size == 2 }
        val now = System.currentTimeMillis()
        sync.send(book.key, Place(1, "live", PlaceKind.Audio, 0.5, "21000", seenAt = now))
        assertThat(sync.places(book.key).map { it.at }).contains("21000")
        val marks = listOf(
            Mark(
                "h",
                1,
                MarkKind.Highlight,
                at = "epubcfi(/6/4!/4/2/1:$now)",
                fraction = 0.0,
                text = "Слово",
                madeAt = now
            ),
            Mark(
                "b",
                1,
                MarkKind.Bookmark,
                at = "epubcfi(/6/4!/4/4/1:$now)",
                fraction = 0.0,
                text = "Тут",
                madeAt = now
            ),
            Mark("a$now", 1, MarkKind.Bookmark, inAudio = true, at = "9000", fraction = 0.0, madeAt = now)
        )
        val before = sync.marks(book.key).size
        marks.forEach { sync.send(book.key, it) }
        sync.send(book.key, marks[0].copy(note = "Мысль", colour = 3))
        val there = sync.marks(book.key)
        assertThat(there).hasSize(before + marks.size)
        assertThat(there.map { it.mark.note to it.mark.colour }).contains("Мысль" to 3)
        marks.forEach { sync.send(book.key, it.copy(deleted = true)) }
        assertThat(sync.marks(book.key)).hasSize(before)
        sync.send(book.key, Sitting("s$now", 1, PlaceKind.Text, now - 60_000, now, 60_000))
    }
}
