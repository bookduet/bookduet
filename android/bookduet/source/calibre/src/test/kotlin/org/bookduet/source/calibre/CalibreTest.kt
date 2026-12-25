package org.bookduet.source.calibre

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.testing.KindTest
import org.junit.Assert.assertThrows
import org.junit.Test

class CalibreTest : KindTest() {

    override val kind by lazy { CalibreKind(http, database.connections()) }
    private val source by lazy { open() as Calibre }

    private fun hasTwoBooks() {
        server.answer("GET /books/ajax/library-info", recorded("libraries.json"))
        server.answer("GET /books/ajax/search/lib1", recorded("ids.json"))
        server.answer("GET /books/ajax/search/lib2", """{"total_num": 0, "book_ids": []}""")
        server.answer("GET /books/ajax/books/lib1", recorded("books.json"))
    }

    @Test
    fun `it connects without a login`() {
        hasTwoBooks()
        assertThat(connect(user = "", key = "").user).isNull()
        assertThat(connect().secrets).containsExactly("password", "secret")
    }

    @Test
    fun `it says when the login is wrong`() {
        server.answer("GET /books", "", 401, "WWW-Authenticate", """Digest realm="calibre", nonce="1", qop="auth"""")
        assertThrows(SourceProblem.WrongLogin::class.java) { connect() }
    }

    @Test
    fun `it is recognised, also when it asks for a login`() = runBlocking<Unit> {
        server.answer("GET /books", "", 401, "WWW-Authenticate", """Digest realm="calibre", nonce="1"""")
        assertThat(kind.isAt(address)).isTrue()
        hasTwoBooks()
        assertThat(kind.isAt(address)).isTrue()
    }

    @Test
    fun `its books come with all that is known of them`() = runBlocking<Unit> {
        hasTwoBooks()
        val (guard, pride) = source.all()
        assertThat(guard.key).isEqualTo("lib1:1")
        assertThat(guard.title).isEqualTo("Белая гвардия")
        assertThat(guard.author).isEqualTo("Михаил Булгаков")
        assertThat(guard.series to guard.seriesNumber).isEqualTo("Булгаков" to 2.0)
        assertThat(guard.language).isEqualTo("ru")
        assertThat(guard.year).isEqualTo(1925)
        assertThat(guard.about).isEqualTo("Киев, 1918.")
        assertThat(guard.genres).containsExactly("Роман", "Классика")
        assertThat(guard.files.map { it.format to it.bytes }).containsExactly("epub" to 149_500L, "fb2" to 217_040L)
        assertThat(guard.cover).isEqualTo("$address/get/cover/1/lib1")
        assertThat(pride.isbn).isEqualTo("9780141439518")
        assertThat(pride.seriesNumber).isNull()
        val opened = source.open(Copy(work = 1, source = "c", key = "lib1:1", format = "epub")) as Opened.There
        assertThat(opened.address.toString()).isEqualTo("$address/get/EPUB/1/lib1")
    }

    @Test
    fun `a library with nothing in it is no problem`() = runBlocking<Unit> {
        server.answer("GET /books/ajax/library-info", recorded("libraries.json"))
        server.answer("GET /books/ajax/search", """{"total_num": 0, "book_ids": []}""")
        assertThat(source.all()).isEmpty()
    }

    @Test
    fun `very many books come in pieces`() = runBlocking<Unit> {
        manyBooks(155_000)
        source.libraries.show(setOf("lib1"))
        var books = 0
        source.books().collect {
            assertThat(it.size).isAtMost(200)
            books += it.size
        }
        assertThat(books).isEqualTo(155_000)
    }

    @Test
    fun `only what changed is asked for`() = runBlocking<Unit> {
        manyBooks(1_000)
        source.libraries.show(setOf("lib1"))
        val before = source.changes.state()
        assertThat(source.changes.state()).isEqualTo(before)
        manyBooks(1_002)
        assertThat(source.changes.state()).isNotEqualTo(before)
        val changed = source.changes.since(before)!!
        server.asked.clear()
        // The last known one comes too: something else may have changed in the same second.
        assertThat(
            changed.books.toList().flatten().map { it.key }
        ).containsExactly("lib1:1002", "lib1:1001", "lib1:1000")
        assertThat(server.asked).hasSize(1)
        assertThat(changed.keys).hasSize(1_002)
        source.libraries.show(setOf("lib1", "lib2"))
        assertThat(source.changes.since(before)).isNull()
        source.libraries.show(emptySet())
        val nothing = source.changes.state()
        source.libraries.show(setOf("lib1"))
        assertThat(source.changes.since(nothing)).isNull()
    }

    private fun manyBooks(count: Int) {
        server.answer("GET /books/ajax/library-info", recorded("libraries.json"))
        server.answer("GET /books/ajax/search/lib2", """{"total_num": 0, "book_ids": []}""")
        server.answerWith { request ->
            if ("ajax/search/lib1" !in request.target) return@answerWith null
            val atMost = request.url.queryParameter("num")!!.toInt()
            val ids = (count downTo 1).take(minOf(atMost, count)).joinToString(",")
            MockResponse(200, headersOf(), """{"total_num": $count, "book_ids": [$ids]}""")
        }
        server.answerWith { request ->
            if ("ajax/books/lib1" !in request.target) return@answerWith null
            val books = request.url.queryParameter("ids")!!.split(',').joinToString(",") {
                val time = "2026-01-01T00:00:00+00:00".replaceRange(0, 4, "%04d".format(1000 + it.toInt() % 9000))
                """"$it": {"title": "Книга $it", "last_modified": "$time", "formats": ["epub"]}"""
            }
            MockResponse(200, headersOf(), "{$books}")
        }
    }

    @Test
    fun `a hidden library is remembered and left out`() = runBlocking<Unit> {
        hasTwoBooks()
        assertThat(source.libraries.all().map { Triple(it.name, it.books, it.shown) })
            .containsExactly(Triple("lib1", 2, true), Triple("lib2", 0, true)).inOrder()
        source.libraries.show(setOf("lib2"))
        assertThat(source.all()).isEmpty()
        val again = kind.open(database.connections().one(Id)!!.copy(user = null), emptyMap())
        assertThat(again.libraries.all().map { it.shown }).containsExactly(false, true).inOrder()
        assertThat(again.sync).isNull()
    }

    @Test
    fun `places go both ways`() = runBlocking<Unit> {
        hasTwoBooks()
        server.answer("GET /books/ajax/book/1/lib3", recorded("book.json"))
        server.answer("GET /books/book-get-last-read-position/lib3/1-EPUB_1-FB2", recorded("places.json"))
        server.answer("POST /books/book-set-last-read-position/lib3/1/EPUB", "")
        val place = source.sync!!.places("lib3:1").single()
        assertThat(place.at).isEqualTo("epubcfi(/6/2!/4/2)")
        assertThat(place.fraction).isEqualTo(0.5)
        assertThat(place.seenAt).isEqualTo(1_798_195_170_215)
        source.sync!!.send("lib3:1", Place(1, "phone", PlaceKind.Text, 0.25, "epubcfi(/6/4!/4/2/1:0)", seenAt = 1))
        assertThat(server.sent.last()).isEqualTo("""{"device":"phone","cfi":"epubcfi(/4/4/2/1:0)","pos_frac":0.25}""")
    }

    @Test
    fun `marks go both ways`() = runBlocking<Unit> {
        hasTwoBooks()
        server.answer("GET /books/ajax/book/1/lib3", recorded("book.json"))
        server.answer("POST /books/book-update-annotations/lib3/1/EPUB", "")
        server.answer("GET /books/book-get-annotations/lib3/1-EPUB_1-FB2", """{"1:EPUB": {}, "1:FB2": {}}""")
        val at = "epubcfi(/6/4!/4/2,/1:0,/1:5)"
        val highlight = Mark("a1", 0, MarkKind.Highlight, false, at, 0.0, "Велик", "?", colour = 2, madeAt = 5_000)
        val bookmark = Mark(
            "b1",
            0,
            MarkKind.Bookmark,
            at = "epubcfi(/6/4!/4/2)",
            fraction = 0.0,
            text = "Глава 2",
            madeAt = 6_000
        )
        source.sync!!.send("lib3:1", highlight)
        val first = server.sent.last()
        source.sync!!.send("lib3:1", bookmark)
        val map = "${first.dropLast(1)},${server.sent.last().drop(1)}"
        server.answer(
            "GET /books/book-get-annotations/lib3/1-EPUB_1-FB2",
            """{"1:EPUB": {"last_read_positions": [], "annotations_map": $map}, "1:FB2": {}}"""
        )
        val back = source.sync!!.marks("lib3:1").map { it.mark }
        assertThat(back).containsExactly(highlight, bookmark.copy(id = "calibre:Глава 2"))
        source.sync!!.send("lib3:1", highlight.copy(deleted = true, changedAt = 7_000))
        assertThat(server.sent.last()).isEqualTo(
            """{"highlight":[{"type":"highlight","timestamp":"1970-01-01T00:00:07Z","removed":true,"uuid":"a1"}]}"""
        )
    }

    /** What Calibre has of the book with only [formats], when all its marks were made in the AZW3. */
    private fun converted(vararg formats: String) {
        server.answer(
            "GET /books/ajax/book/1/lib3",
            recorded(
                "book.json"
            ).replace(Regex(""""formats": ?\[[^]]*]"""), """"formats":["${formats.joinToString("\",\"")}"]""")
        )
        val marks = """{"highlight": [{"type": "highlight", "timestamp": "1970-01-01T00:00:05Z", "uuid": "a1", """ +
            """"highlighted_text": "Велик", "start_cfi": "/2/4/1:0", "end_cfi": "/2/4/1:5", "spine_index": 1}], """ +
            """"bookmark": [{"type": "bookmark", "timestamp": "1970-01-01T00:00:06Z", "title": "Bookmark 1", """ +
            """"pos_type": "epubcfi", "pos": "epubcfi(/4/2/4)"}]}"""
        server.answerWith { request ->
            val asked = request.target.substringAfter(
                "/book-get-annotations/lib3/",
                ""
            ).ifEmpty { return@answerWith null }
            val all = asked.split('_').joinToString(",") {
                val format = it.substringAfter('-')
                """"1:$format": {"annotations_map": ${if (format == "AZW3") marks else "{}"}}"""
            }
            MockResponse(200, headersOf(), "{$all}")
        }
        server.answer("POST /books/book-update-annotations/lib3/1/", "")
    }

    @Test
    fun `marks made in one format stay when the book gets another`() = runBlocking<Unit> {
        hasTwoBooks()
        val sync = source.sync!!
        converted("azw3")
        val before = sync.marks("lib3:1")
        assertThat(before.map { it.id }).containsExactly("a1", "calibre:Bookmark 1")
        converted("azw3", "epub")
        assertThat(sync.marks("lib3:1")).isEqualTo(before)
        // Each is changed where it is, and a new one is made in the format that is read.
        for (known in before) {
            sync.send("lib3:1", known.mark.copy(deleted = true))
            assertThat(server.asked.last()).isEqualTo("POST /books/book-update-annotations/lib3/1/AZW3")
        }
        sync.send("lib3:1", before[0].mark.copy(id = "new"))
        assertThat(server.asked.last()).isEqualTo("POST /books/book-update-annotations/lib3/1/EPUB")
        // When the old format goes, they aren't shown any more. Calibre says of none that it was taken away.
        converted("epub")
        assertThat(sync.marks("lib3:1")).isEmpty()
        assertThat(sync.namesGone).isTrue()
    }

    @Test
    fun `of two formats, the mark that is still there counts`() = runBlocking<Unit> {
        hasTwoBooks()
        server.answer("GET /books/ajax/book/1/lib3", recorded("book.json"))
        fun mark(more: String) = """{"annotations_map": {"bookmark": [{"type": "bookmark", "title": "Bookmark 1", """ +
            """"timestamp": "1970-01-01T00:00:06Z", "pos_type": "epubcfi", $more}]}}"""
        server.answer(
            "GET /books/book-get-annotations/lib3/1-EPUB_1-FB2",
            """{"1:EPUB": ${mark(""""removed": true, "pos": """"")}, "1:FB2": ${mark(""""pos": "epubcfi(/4/2)"""")}}"""
        )
        assertThat(source.sync!!.marks("lib3:1").single().mark.deleted).isFalse()
    }
}
