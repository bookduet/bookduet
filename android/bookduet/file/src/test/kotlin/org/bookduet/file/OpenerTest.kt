package org.bookduet.file

import android.content.Context
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class OpenerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val opener = Opener(ApplicationProvider.getApplicationContext())

    private fun open(file: File) = runBlocking { opener.open(file.path, "Город") }

    private fun problemWith(file: File): Why = assertThrows(CantOpen::class.java) { open(file).close() }.why

    private fun file(name: String, bytes: ByteArray) = folder.newFile(name).apply { writeBytes(bytes) }

    private fun sample(name: String) =
        file(name, checkNotNull(javaClass.getResourceAsStream("/samples/$name")).use { it.readBytes() })

    private fun zip(vararg files: Pair<String, String>, names: Charset = Charsets.UTF_8) =
        ByteArrayOutputStream().also {
            ZipOutputStream(it, names).use { zip ->
                files.forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                }
            }
        }.toByteArray()

    private fun BookFiles.text(entry: String = BookFiles.Whole) = checkNotNull(open(entry)).use {
        it.readBytes().decodeToString()
    }

    @Test
    fun `every sample opens as what it is, whatever its name says`() {
        val kinds = listOf("town.epub", "town.fb2", "town.fb2.zip", "town.txt", "town.azw3", "town.mobi", "town.cbz")
            .associateWith {
                open(
                    sample(it).also { file -> file.renameTo(File(file.path + ".bin")) }.let { file ->
                        File(
                            file.path + ".bin"
                        )
                    }
                ).format
            }
        assertThat(kinds).containsExactly(
            "town.epub", BookFiles.Format.Epub,
            "town.fb2", BookFiles.Format.FictionBook,
            "town.fb2.zip", BookFiles.Format.FictionBook,
            "town.txt", BookFiles.Format.FictionBook,
            "town.azw3", BookFiles.Format.Kindle,
            "town.mobi", BookFiles.Format.Kindle,
            "town.cbz", BookFiles.Format.Epub
        )
    }

    @Test
    fun `an epub gives what it has and nothing beside it`() {
        val container = """<container><rootfiles><rootfile full-path="a.opf"/></rootfiles></container>"""
        val book = open(
            file(
                "a.epub",
                zip(
                    "META-INF/container.xml" to container,
                    "a.opf" to "<package/>",
                    "../out" to "x"
                )
            )
        )
        assertThat(book.entries).containsExactly("META-INF/container.xml", container.length.toLong(), "a.opf", 10L)
        assertThat(book.open("../out")).isNull()
        assertThat(book.open("nothing")).isNull()
        assertThat(book.text("a.opf")).isEqualTo("<package/>")
    }

    @Test
    fun `a locked epub is not opened, one that only hides its fonts is`() {
        val container = "META-INF/container.xml" to
            """<container><rootfiles><rootfile full-path="a.opf"/></rootfiles></container>"""
        val package1 = "a.opf" to "<package/>"
        fun hidden(by: String) = "META-INF/encryption.xml" to
            """<encryption><EncryptedData><EncryptionMethod Algorithm="$by"/></EncryptedData></encryption>"""
        assertThat(
            problemWith(file("adobe", zip(container, package1, "META-INF/rights.xml" to "")))
        ).isEqualTo(Why.Protected)
        assertThat(
            problemWith(file("aes", zip(container, package1, hidden("http://www.w3.org/2001/04/xmlenc#aes128-cbc"))))
        )
            .isEqualTo(Why.Protected)
        open(file("fonts", zip(container, package1, hidden("http://www.idpf.org/2008/embedding")))).close()
    }

    @Test
    fun `an epub whose names stand for gigabytes is refused before they are read`() {
        val laughs = """<!DOCTYPE c [<!ENTITY a "aaaa"><!ENTITY b "&a;&a;">]>""" +
            """<container><rootfile full-path="&b;"/></container>"""
        assertThat(problemWith(file("laughs", zip("META-INF/container.xml" to laughs)))).isEqualTo(Why.Damaged)
    }

    @Test
    fun `a file that can't be a book says why`() {
        assertThat(problemWith(file("cut.epub", sample("town.epub").readBytes().copyOf(2000)))).isEqualTo(Why.Damaged)
        assertThat(problemWith(file("empty.txt", ByteArray(0)))).isEqualTo(Why.Damaged)
        assertThat(problemWith(file("a.cbr", "Rar!\u001A\u0007".toByteArray()))).isEqualTo(Why.Rar)
        assertThat(problemWith(file("a.kfx", "CONT\u0002\u0000".toByteArray()))).isEqualTo(Why.Kfx)
        assertThat(problemWith(file("a.bin", ByteArray(100)))).isEqualTo(Why.Unknown)
        assertThat(problemWith(File(folder.root, "gone.epub"))).isEqualTo(Why.Gone)
    }

    @Test
    fun `a file of another app that is gone is said to be gone`() {
        val address = "content://books/1"
        shadowOf(ApplicationProvider.getApplicationContext<Context>().contentResolver)
            .registerInputStreamSupplier(address.toUri()) { throw IllegalArgumentException("Failed to determine") }
        val problem = assertThrows(CantOpen::class.java) { runBlocking { opener.open(address, "Город") } }
        assertThat(problem.why).isEqualTo(Why.Gone)
    }

    @Test
    fun `an old zip names its files in letters of its own`() {
        val book = "Книга.fb2" to "<FictionBook><body>Снег</body></FictionBook>"
        assertThat(open(file("old.zip", zip(book, names = Charset.forName("IBM866")))).text()).contains("Снег")
    }

    @Test
    fun `a zipped book is a book, also with its cover beside it`() {
        val book = "BOOK.FB2" to "<FictionBook><body>Снег</body></FictionBook>"
        assertThat(open(file("a.zip", zip(book))).text()).contains("Снег")
        assertThat(open(file("b.zip", zip("cover.jpg" to "", book, "about.txt" to "a"))).text()).contains("Снег")
        assertThat(open(file("a.cbz", zip("1.jpg" to "a", "about.txt" to "b"))).format).isEqualTo(BookFiles.Format.Epub)
    }

    @Test
    fun `an old text is read in its own encoding and becomes chapters`() {
        val book = open(sample("town.txt")).text()
        assertThat(book).contains("<title><p>Глава 2</p></title>")
        assertThat(book).contains("фонарщик")
        assertThat(book.split("<section>")).hasSize(4)
    }

    @Test
    fun `a FictionBook in UTF-16 is given to the page as UTF-8`() {
        val text = """<?xml version="1.0" encoding="utf-16"?><FictionBook><body>Снег</body></FictionBook>"""
        val book = open(file("wide.fb2", "\uFEFF$text".toByteArray(Charsets.UTF_16LE))).text()
        assertThat(
            book
        ).isEqualTo("""<?xml version="1.0" encoding="utf-8"?><FictionBook><body>Снег</body></FictionBook>""")
    }

    @Test
    fun `the pages of a comic go by their numbers`() {
        assertThat(
            listOf("p10.jpg", "p9.jpg", "P1.jpg").sortedWith(ByNumbers)
        ).containsExactly("P1.jpg", "p9.jpg", "p10.jpg").inOrder()
    }

    @Test
    fun `a book that takes long to copy holds up no other`() {
        val resolver = shadowOf(ApplicationProvider.getApplicationContext<Context>().contentResolver)
        val slow = CountDownLatch(1)
        val asked = CountDownLatch(1)
        resolver.registerInputStreamSupplier("content://books/slow".toUri()) {
            asked.countDown()
            slow.await()
            "<FictionBook/>".byteInputStream()
        }
        resolver.registerInputStreamSupplier("content://books/quick".toUri()) { "<FictionBook/>".byteInputStream() }
        val opening = thread { runBlocking { opener.open("content://books/slow", "Slow").close() } }
        asked.await()
        runBlocking { withTimeout(5_000) { opener.open("content://books/quick", "Quick").close() } }
        assertThat(opening.isAlive).isTrue()
        slow.countDown()
        opening.join()
    }
}
