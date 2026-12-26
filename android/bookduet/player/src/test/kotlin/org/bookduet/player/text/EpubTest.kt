package org.bookduet.player.text

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.bookduet.file.Opener
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EpubTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val container =
        """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>
        <rootfile full-path="OPS/book.opf"/></rootfiles></container>"""

    private fun packaged(manifest: String, spine: String) =
        """<package xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:language>en</dc:language></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""

    private fun page(body: String) =
        """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">""" +
            "<head><title>No</title></head><body>$body</body></html>"

    private fun read(vararg files: Pair<String, String>): BookText {
        val file = File(folder.root, "book.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            (files.toList() + ("META-INF/container.xml" to container)).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
        val opener = Opener(ApplicationProvider.getApplicationContext())
        return runBlocking { opener.open(file.path, "Book") }.use { Epub(it, null).read() }
    }

    /** The only document of a book, called [name] and of the type [type]. */
    private fun readOne(document: String, name: String = "a.xhtml", type: String = "application/xhtml+xml") = read(
        "OPS/book.opf" to packaged(
            """<item id="a" href="$name" media-type="$type"/>""",
            """<itemref idref="a"/>"""
        ),
        "OPS/$name" to document
    ).chapters.single().sentences

    private fun BookText.said() = chapters.map { chapter -> chapter.sentences.map { it.text } }

    @Test
    fun `chapters are named by the contents`() {
        val text = read(
            "OPS/book.opf" to packaged(
                """<item id="n" href="nav.xhtml" properties="nav"/><item id="a" href="text/a%20b.xhtml"/>
                <item id="b" href="text/b.xhtml"/><item id="c" href="text/c.xhtml"/>""",
                """<itemref idref="n"/><itemref idref="a"/><itemref idref="b"/><itemref idref="c" linear="no"/>"""
            ),
            "OPS/nav.xhtml" to page(
                """<nav epub:type="toc"><ol><li><a href="text/a%20b.xhtml">The <i>first</i></a></li>
                <li><a href="text/b.xhtml#two">The second</a></li></ol></nav>
                <nav epub:type="page-list"><ol><li><a href="text/b.xhtml">1</a></li></ol></nav>"""
            ),
            "OPS/text/a b.xhtml" to page("<h1>One</h1><p>He came in. She&nbsp;left&hellip;</p>"),
            "OPS/text/b.xhtml" to page("""<p>Still one.</p><h1 id="two">Two</h1><p>Rain.</p>"""),
            "OPS/text/c.xhtml" to page("<p>A note.</p>")
        )

        assertThat(text.language).isEqualTo(Locale.ENGLISH)
        assertThat(text.chapters.map { it.title }).containsExactly("The first", "The second").inOrder()
        assertThat(text.said().last()).containsExactly("Two", "Rain.").inOrder()
        assertThat(text.said().first().first()).isEqualTo("One")
        assertThat(text.said().first().last()).isEqualTo("Still one.")
        // The spine is the third in the package, and the file the second in it.
        assertThat(text.chapters[0].sentences[0].at).isEqualTo("epubcfi(/6/4!/4/2/1:0)")
        assertThat(text.chapters[1].sentences[1].range).isEqualTo("epubcfi(/6/6!/4,/6/1:0,/6/1:5)")
    }

    @Test
    fun `an old book has its contents in another file`() {
        val text = read(
            "OPS/book.opf" to packaged(
                """<item id="x" href="toc.ncx" media-type="application/x-dtbncx+xml"/><item id="a" href="a.html"/>""",
                """<itemref idref="a"/>"""
            ),
            "OPS/toc.ncx" to """<ncx><docTitle><text>Book</text></docTitle><navMap>
                <navPoint><navLabel><text>Chapter 1</text></navLabel><content src="a.html"/></navPoint>
                </navMap></ncx>""",
            "OPS/a.html" to page("<p>Text.</p>")
        )

        assertThat(text.chapters.single().title).isEqualTo("Chapter 1")
    }

    @Test
    fun `notes and what isn't text stay silent`() {
        val text = read(
            "OPS/book.opf" to packaged("""<item id="a" href="a.html"/>""", """<itemref idref="a"/>"""),
            "OPS/a.html" to page(
                """<script>var a;</script><p>A word<a epub:type="noteref" href="#n">1</a> here.</p>
                <aside epub:type="footnote" id="n"><p>Explained.</p></aside>"""
            )
        )

        assertThat(text.said()).containsExactly(listOf("A word here."))
        assertThat(text.chapters.single().sentences.single().range)
            .isEqualTo("epubcfi(/6/2!/4,/4/1:0,/4/3:6)")
    }

    @Test(timeout = 10_000)
    fun `files that are empty or cut short don't hold a voice up`() {
        val text = read(
            "OPS/book.opf" to packaged(
                """<item id="n" href="nav.xhtml" properties="nav"/><item id="e" href="e.html"/>
                <item id="a" href="a.html"/>""",
                """<itemref idref="e"/><itemref idref="a"/>"""
            ),
            "OPS/nav.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><nav><a href="a.html">One""",
            "OPS/e.html" to "",
            "OPS/a.html" to page("<p>Here.</p>")
        )
        assertThat(text.said()).containsExactly(listOf("Here."))

        val cut = packaged("", "").substringBefore("</spine>")
        assertThat(read("OPS/book.opf" to cut, "OPS/a.html" to page("")).chapters).isEmpty()
    }

    @Test
    fun `a language in three letters is the same as in two`() {
        val file = packaged("""<item id="a" href="a.html"/>""", """<itemref idref="a"/>""").replace(">en<", ">eng<")
        assertThat(read("OPS/book.opf" to file, "OPS/a.html" to page("<p>One.</p>")).language).isEqualTo(Locale.ENGLISH)
    }

    @Test
    fun `the number of a note is skipped, and what is behind it keeps its place`() {
        val text = read(
            "OPS/book.opf" to packaged("""<item id="a" href="a.xhtml"/>""", """<itemref idref="a"/>"""),
            "OPS/a.xhtml" to page(
                """<p>One<sup><a href="#n">12</a></sup> dog.</p>""" +
                    """<p><a href="#a">1</a> The note on page <a href="#b">7</a>.</p>"""
            )
        )
        val sentences = text.chapters.single().sentences
        assertThat(sentences.map { it.text }).containsExactly("One dog.", "1 The note on page 7.").inOrder()
        assertThat(sentences.first().range).isEqualTo("epubcfi(/6/2!/4,/2/1:0,/2/3:5)")
    }

    @Test
    fun `a page that isn't quite right is mended as the page does it`() {
        val text = read(
            "OPS/book.opf" to packaged("""<item id="a" href="a.html"/>""", """<itemref idref="a"/>"""),
            "OPS/a.html" to "<html><head><title>No</title><body><p>One.<br>Two.<p>Three.</body></html>"
        )

        assertThat(text.said()).containsExactly(listOf("One.", "Two.", "Three."))
        assertThat(text.chapters.single().sentences.map { it.at })
            .containsExactly("epubcfi(/6/2!/4/2/1:0)", "epubcfi(/6/2!/4/2/3:0)", "epubcfi(/6/2!/4/4/1:0)").inOrder()
    }

    @Test
    fun `a name with a bare percent sign is a name like any other`() {
        assertThat(readOne(page("<p>Wool.</p>"), name = "100% wool.xhtml").map { it.text }).containsExactly("Wool.")
    }

    @Test
    fun `the end of a line is one letter, whatever system wrote it`() {
        val wrong = "<html><body><p>One\r\ntwo.\rThree. Four.</body></html>"
        assertThat(readOne(wrong).map { it.at }).containsExactly(
            "epubcfi(/6/2!/4/2/1:0)", "epubcfi(/6/2!/4/2/1:9)", "epubcfi(/6/2!/4/2/1:16)"
        ).inOrder()
    }

    /** A browser that takes a document as HTML adds a head, and a body to a table. */
    @Test
    fun `what the page takes as HTML is counted as HTML`() {
        val table = "<body><table><tr><td>One.</td></tr></table></body></html>"
        val asHtml = "epubcfi(/6/2!/4/2/2/2/2/1:0)"
        val whole = """<html xmlns="http://www.w3.org/1999/xhtml">$table"""
        assertThat(readOne(whole).single().at).isEqualTo("epubcfi(/6/2!/2/2/2/2/1:0)")
        assertThat(readOne(whole, "a.html", "text/html").single().at).isEqualTo(asHtml)
        assertThat(readOne("<html>$table").single().at).isEqualTo(asHtml)
        // XML knows no such name, unless the document says that it is XHTML.
        val named = whole.replace("One.", "One&hellip;")
        assertThat(readOne("<!DOCTYPE html>$named").single().at).isEqualTo(asHtml)
        val strict = """<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/xhtml11.dtd">"""
        assertThat(readOne(strict + named).single().run { text to at })
            .isEqualTo("One…" to "epubcfi(/6/2!/2/2/2/2/1:0)")
    }

    @Test
    fun `a linked number that isn't a note is said`() {
        fun link(text: String) = """<a href="#n">$text</a>"""
        val chart = "The chart (${link("12")}) and John 3:${link("16")}."
        val text = readOne(page("<p>$chart “Yes.”${link("7")} The town[${link("1")}].</p>"))
        assertThat(text.joinToString(" ") { it.text })
            .isEqualTo("The chart (12) and John 3:16. “Yes.” The town[].")
    }

    @Test
    fun `a document stays XHTML whatever its comments and its doctype say`() {
        fun said(before: String, text: String) = readOne(
            """$before<html xmlns="http://www.w3.org/1999/xhtml"><head><title/><script src="a.js"/></head>""" +
                "<body><p>$text</p></body></html>"
        ).single().text
        assertThat(said("<!DOCTYPE html><!-- &nbsp; -->", "One.")).isEqualTo("One.")
        val old = """<!DOCTYPE html PUBLIC "-//W3C//DTD HTML 4.0//EN" "http://www.w3.org/TR/html4.dtd">"""
        assertThat(said(old, "One&ndash;two.")).startsWith("One")
    }

    @Test
    fun `a sentence without an end is said in pieces`() {
        val pieces = sentencesIn("abcd ".repeat(1_000_000), Locale.ENGLISH)
        assertThat(pieces.size).isGreaterThan(10_000)
    }
}
