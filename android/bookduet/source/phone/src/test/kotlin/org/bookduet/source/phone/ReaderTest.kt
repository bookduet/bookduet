package org.bookduet.source.phone

import android.content.Context
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.bookduet.store.FolderFile
import org.bookduet.store.Refused.Why
import org.bookduet.testing.TestFolders
import org.bookduet.testing.lockedByAdobe
import org.bookduet.testing.lockedByAmazon
import org.bookduet.testing.sample
import org.bookduet.testing.zipWith
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Every kind of file, read as the scan reads it. */
@RunWith(RobolectricTestRunner::class)
class ReaderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folders = Robolectric.buildContentProvider(TestFolders::class.java).create(TestFolders.Info).get()
    private val documents = Documents(context.contentResolver)
    private val reader = Reader(context, Covers(context))

    /** Of the file read last. */
    private var cover: String? = null

    private fun read(name: String, bytes: ByteArray = sample(name)): FolderFile {
        folders.put("Books/$name", bytes)
        val doc = documents.inside(checkNotNull(documents.root(folders.picked("Books"))))!!.first { it.name == name }
        return checkNotNull(reader.read("s", doc))
    }

    private fun info(name: String, bytes: ByteArray = sample(name)): Info {
        val file = read(name, bytes)
        assertWithMessage(name).that(file.refused).isNull()
        cover = file.cover
        return file.what
    }

    private fun why(name: String, bytes: ByteArray) = read(name, bytes).refused

    private fun shapeOf(cover: String?) = BitmapFactory.decodeFile(checkNotNull(cover)).let { it.width to it.height }

    @Test
    fun epub() {
        val info = info("alice.epub")
        assertThat(info).isEqualTo(
            Info(
                title = "Alice's Adventures in Wonderland",
                author = "Lewis Carroll",
                series = "Alice",
                seriesNumber = 1.0,
                language = "en-GB",
                about = "A girl follows a white rabbit.",
                genres = listOf("Fantasy", "Children's books"),
                pages = 1,
                year = 1865,
                isbn = "9780000000002"
            )
        )
        assertThat(shapeOf(cover)).isEqualTo(60 to 90)
    }

    @Test
    fun `an EPUB as calibre writes them`() {
        val old = """<package xmlns="http://www.idpf.org/2007/opf" version="2.0"><metadata
            xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
            <dc:title>Каштанка</dc:title><dc:creator opf:role="trl">Someone Else</dc:creator>
            <dc:creator opf:role="aut" opf:file-as="Чехов, Антон">Чехов, Антон</dc:creator>
            <meta name="calibre:series" content="Рассказы"/><meta name="calibre:series_index" content="2.5"/>
            <dc:identifier opf:scheme="ISBN">978-0-00-000000-2</dc:identifier><meta name="cover" content="pic"/>
            </metadata><manifest><item id="pic" href="cover.png" media-type="image/png"/></manifest><spine/>
            </package>"""
        val info = info("k.epub", zipWith(sample("alice.epub"), "OPS/book.opf" to old))
        assertThat(info.title).isEqualTo("Каштанка")
        assertThat(info.author).isEqualTo("Антон Чехов")
        assertThat(info.series to info.seriesNumber).isEqualTo("Рассказы" to 2.5)
        assertThat(info.isbn).isEqualTo("9780000000002")
        assertThat(cover).isNotNull()
    }

    @Test
    fun `an EPUB with scrambled fonts isn't protected, any other lock is`() {
        fun locked(way: String) = zipWith(
            sample("alice.epub"),
            "META-INF/encryption.xml" to "<encryption><EncryptionMethod Algorithm=\"$way\"/></encryption>"
        )
        assertThat(why("fonts.epub", locked("http://www.idpf.org/2008/embedding"))).isNull()
        assertThat(why("shop.epub", locked("http://www.w3.org/2001/04/xmlenc#aes256-cbc"))).isEqualTo(Why.Protected)
        assertThat(why("loan.epub", zipWith(sample("alice.epub"), "META-INF/license.lcpl" to "{}")))
            .isEqualTo(Why.Protected)
        val adobe = read("adobe.epub", lockedByAdobe(sample("alice.epub")))
        assertThat(adobe.refused).isEqualTo(Why.ProtectedByAdobe)
        assertThat(adobe.what.title to adobe.what.author)
            .isEqualTo("Alice's Adventures in Wonderland" to "Lewis Carroll")
    }

    @Test
    fun fictionBook() {
        val info = info("kashtanka.fb2")
        assertThat(info).isEqualTo(
            Info(
                title = "Каштанка",
                author = "Антон Чехов",
                series = "Рассказы",
                seriesNumber = 2.0,
                language = "ru",
                about = "Рассказ о собаке,\nкоторая потерялась.",
                genres = listOf("Classics", "Children's books"),
                pages = 1,
                year = 1887
            )
        )
        assertThat(shapeOf(cover)).isEqualTo(60 to 90)
        assertThat(info("kashtanka.fb2.zip")).isEqualTo(info)
    }

    @Test
    fun `a FictionBook in any encoding`() {
        val text = String(sample("kashtanka.fb2"), Cyrillic)
        fun with(name: String) = text.replace("windows-1251", name).toByteArray(charset(name))
        listOf(
            "utf-8",
            "koi8-r",
            "iso-8859-5"
        ).forEach { assertThat(info("$it.fb2", with(it)).title).isEqualTo("Каштанка") }
        val silent = text.replace(Regex("<\\?xml.*\\?>"), "")
        assertThat(info("none.fb2", silent.toByteArray()).title).isEqualTo("Каштанка")
        assertThat(info("none-1251.fb2", silent.toByteArray(Cyrillic)).title).isEqualTo("Каштанка")
        assertThat(info("marked.fb2", "\uFEFF".toByteArray() + with("utf-8")).title).isEqualTo("Каштанка")
    }

    @Test
    fun kindle() {
        listOf("alice.azw3", "alice.mobi").forEach { name ->
            val info = info(name)
            assertThat(info.copy(genres = emptyList())).isEqualTo(
                Info(
                    title = "Alice's Adventures in Wonderland",
                    author = "Lewis Carroll",
                    language = "en",
                    about = "A girl follows a white rabbit.",
                    pages = if (name == "alice.azw3") 2 else 1,
                    year = 1865,
                    isbn = "9780000000002"
                )
            )
            assertThat(info.genres).containsExactly("Fantasy", "Children's books")
            assertThat(cover).isNotNull()
        }
    }

    @Test
    fun `a protected Kindle book is refused with its name`() {
        val file = read("Dune.azw", lockedByAmazon(sample("alice.azw3")))
        assertThat(file.refused).isEqualTo(Why.ProtectedByAmazon)
        assertThat(file.what.author).isEqualTo("Lewis Carroll")
        assertThat(
            why("new.azw", "\u00eaDRMION\u00ee".toByteArray(Charsets.ISO_8859_1))
        ).isEqualTo(Why.ProtectedByAmazon)
        assertThat(why("book.aax", ByteArray(9))).isEqualTo(Why.ProtectedByAmazon)
    }

    @Test
    fun sound() {
        val alice = info("alice.m4b")
        assertThat(alice.album).isEqualTo("Alice's Adventures in Wonderland")
        assertThat(alice.author).isEqualTo("Lewis Carroll")
        assertThat(alice.narrator).isEqualTo("Nora Reader")
        assertThat(alice.year).isEqualTo(2024)
        assertThat(alice.genres).isEmpty()
        assertThat(alice.millis).isEqualTo(60_000)
        assertThat(cover).isNotNull()
        listOf("raven.mp3" to 65, "raven.opus" to 30, "raven.flac" to 30).forEach { (name, seconds) ->
            val raven = info(name)
            assertWithMessage(name).that(raven.title).isEqualTo("The Raven")
            assertWithMessage(name).that(raven.author).isEqualTo("Edgar Allan Poe")
            assertWithMessage(name).that((raven.millis!! + 500) / 1_000).isEqualTo(seconds)
        }
        info("raven.mp3")
        assertThat(cover).isNotNull()
        assertThat(info("raven.aac").millis!! / 1_000).isIn(29..31)
    }

    /** Only a phone can open a PDF: Robolectric has no reader for them. */
    @Test
    fun `names in a PDF`() {
        fun names(text: String) = namesInPdf(text).let { it.title to it.author }
        fun named(info: String, more: String = "") =
            names("2 0 obj <</Title (Bibliography)>> endobj 12 0 obj <<$info>> endobj $more trailer <</Info 12 0 R>>")
        assertThat(names(String(sample("raven.pdf"), Charsets.ISO_8859_1))).isEqualTo("The Raven" to "Edgar Allan Poe")
        assertThat(named("/Title(A \\(short\\) \\101)/Author <FEFF04270435044504320020>"))
            .isEqualTo("A (short) A" to "Чехв")
        assertThat(named("/Title (Microsoft Word - raven.doc) /Author ()")).isEqualTo(null to null)
        // Bookmarks have titles too.
        assertThat(named("/Producer (x)", "112 0 obj <</Title (Notes)>> endobj")).isEqualTo(null to null)
        assertThat(names("2 0 obj <</Title (Bibliography)>> endobj trailer <</Root 1 0 R>>")).isEqualTo(null to null)
        // A corrected one is written after the first.
        assertThat(named("/Title (Old)", "12 0 obj <</Title (New)>> endobj")).isEqualTo("New" to null)
        assertThat(named("/Title (ab)", "<</Encrypt 9 0 R>>")).isEqualTo(null to null)
    }

    @Test
    fun `endings that mean the same`() {
        listOf("a.m4a", "a.mp4").forEach { assertThat(info(it, sample("alice.m4b")).author).isEqualTo("Lewis Carroll") }
        assertThat(info("a.ogg", sample("raven.opus")).title).isEqualTo("The Raven")
        assertThat(info("a.PRC", sample("alice.mobi")).author).isEqualTo("Lewis Carroll")
        assertThat(info("a.FB2", sample("kashtanka.fb2")).author).isEqualTo("Антон Чехов")
        assertThat(listOf("a.txt", "a.cbz", "epub", "a.fb2.gz", "a.zip").mapNotNull(::formatOf)).isEmpty()
    }

    @Test
    fun `whatever is broken is refused, and nothing stops`() {
        val all = listOf(
            "alice.epub", "alice.azw3", "alice.mobi", "kashtanka.fb2", "kashtanka.fb2.zip", "alice.m4b", "raven.mp3",
            "raven.opus", "raven.flac"
        )
        all.forEach { name ->
            val whole = sample(name)
            assertWithMessage("empty $name").that(why("0-$name", ByteArray(0))).isEqualTo(Why.Damaged)
            assertWithMessage("not $name").that(why("1-$name", "Not a book".toByteArray())).isEqualTo(Why.Damaged)
            assertWithMessage("noise as $name").that(why("2-$name", ByteArray(5_000) { (it * 31 % 251).toByte() }))
                .isEqualTo(Why.Damaged)
            // Each part of the start overwritten in turn: no parser may trust a number it reads.
            (0 until minOf(whole.size, 2_000) step 50).forEach { at ->
                read("3-$name", whole.copyOf().also { it.fill(-1, at, minOf(at + 40, whole.size)) })
            }
        }
        listOf("alice.epub", "alice.azw3", "alice.mobi", "kashtanka.fb2", "kashtanka.fb2.zip").forEach { name ->
            val whole = sample(name)
            assertWithMessage("half of $name").that(why("4-$name", whole.copyOf(whole.size / 2))).isEqualTo(Why.Damaged)
        }
    }

    @Test
    fun `a doctype can't blow up a book`() {
        val bomb = """<!DOCTYPE x [<!ENTITY a "ha"><!ENTITY b "&a;&a;&a;">]>"""
        val text = String(
            sample("kashtanka.fb2"),
            Cyrillic
        ).replace("?>", "?>$bomb").replace(">Каштанка<", ">Каштанка&b;<")
        assertThat(info("bomb.fb2", text.toByteArray(Cyrillic)).title).doesNotContain("ha")
    }

    @Test
    fun `a large cover is kept small`() {
        val large = android.graphics.Bitmap.createBitmap(3000, 4500, android.graphics.Bitmap.Config.ARGB_8888)
        val png = java.io.ByteArrayOutputStream()
            .also { large.compress(android.graphics.Bitmap.CompressFormat.PNG, 1, it) }.toByteArray()
        val cover = Covers(context).keep(Doc("k", "", "", false, 1, 1), png)
        assertThat(shapeOf(cover)).isEqualTo(480 to 720)
        assertThat(File(cover!!).length()).isLessThan(100_000)
        assertThat(Covers(context).keep(Doc("k", "", "", false, 1, 1), ByteArray(10))).isNull()
    }
}
