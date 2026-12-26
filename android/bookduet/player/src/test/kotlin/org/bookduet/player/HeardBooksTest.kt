package org.bookduet.player

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Choices
import org.bookduet.library.Hearing
import org.bookduet.library.WhySilent
import org.bookduet.sources.Opened
import org.bookduet.store.FoundFile
import org.bookduet.testing.lockedByAdobe
import org.bookduet.testing.lockedByAmazon
import org.bookduet.testing.sample
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class HeardBooksTest {
    private val listener = Listener()
    private var books = 0

    @After
    fun close() = listener.close()

    /** Of a book on the phone only: a server reads whatever it has. */
    private fun hearing(vararg files: FoundFile, source: String = "phone", language: String = "en"): Hearing {
        val work = listener.book(*files, title = "Book ${books++}", source = source, language = language)
        return waitFor { listener.aloud.of(work).first() }
    }

    private fun saved(name: String, bytes: ByteArray) = File(listener.context.cacheDir, name).run {
        writeBytes(bytes)
        FoundFile(extension, bytes = length(), saved = path)
    }

    /** What is said in the end. */
    private fun settled(work: Long): Hearing? = waitFor {
        var last: Hearing? = null
        withTimeoutOrNull(700) { listener.aloud.of(work).collect { last = it } }
        last
    }

    /** With one document, called [name]. */
    private fun epubOf(name: String) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            mapOf(
                "META-INF/container.xml" to "<container><rootfile full-path='a.opf'/></container>",
                "a.opf" to """<package><manifest><item id="a" href="$name"/></manifest>
                    <spine><itemref idref="a"/></spine></package>""",
                name to "<html><body><p>Wool.</p></body></html>"
            ).forEach { (file, text) ->
                zip.putNextEntry(ZipEntry(file))
                zip.write(text.toByteArray())
            }
        }
    }.toByteArray()

    private fun zipOf(name: String) = File(listener.context.cacheDir, "pictures.zip").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(byteArrayOf(1, 2, 3))
        }
    }.path

    @Test
    fun `every format of words can be heard`() {
        listOf("epub", "kepub", "fb2", "fb2.zip", "azw3", "azw", "mobi", "prc", "txt", "pdf").forEach { format ->
            assertThat(hearing(FoundFile(format))).isEqualTo(Hearing.Yes)
        }
        assertThat(hearing(FoundFile("cbz"), FoundFile("m4b"))).isEqualTo(Hearing.Yes)
        assertThat(hearing(FoundFile("cbz"), FoundFile("mobi"))).isEqualTo(Hearing.Yes)
    }

    @Test
    fun `a comic can't be heard, nor what the app can't open`() {
        assertThat(hearing(FoundFile("cbz"))).isEqualTo(Hearing.No(WhySilent.Pictures))
        assertThat(hearing(FoundFile("lit"))).isEqualTo(Hearing.No(WhySilent.Format))
        assertThat(hearing(FoundFile("lit"), FoundFile("cbr"))).isEqualTo(Hearing.No(WhySilent.Pictures))
    }

    @Test
    @Config(sdk = [34])
    fun `Android 14 tells no words of a PDF`() {
        assertThat(hearing(FoundFile("pdf"))).isEqualTo(Hearing.No(WhySilent.OldAndroid))
    }

    @Test
    fun `a zip is looked into once it is on the phone`() {
        assertThat(hearing(FoundFile("zip"))).isEqualTo(Hearing.Yes)
        assertThat(hearing(FoundFile("zip", saved = zipOf("1.jpg")))).isEqualTo(Hearing.No(WhySilent.Pictures))
    }

    @Test
    fun `a book on the phone is looked into, whatever it is called`() {
        assertThat(hearing(saved("good.azw3", sample("alice.azw3")))).isEqualTo(Hearing.Yes)
        assertThat(hearing(saved("good.epub", sample("alice.epub")))).isEqualTo(Hearing.Yes)
        val locked = Hearing.No(WhySilent.Locked)
        assertThat(hearing(saved("locked.azw3", lockedByAmazon(sample("alice.azw3"))))).isEqualTo(locked)
        assertThat(hearing(saved("locked.epub", lockedByAdobe(sample("alice.epub"))))).isEqualTo(locked)
        assertThat(hearing(saved("comic.epub", sample("town.cbz")))).isEqualTo(Hearing.No(WhySilent.Pictures))
        assertThat(hearing(saved("broken.epub", byteArrayOf(0, 1, 2)))).isEqualTo(Hearing.No(WhySilent.Format))
    }

    @Test
    fun `a server may read what the phone can't`() {
        val work = listener.book(FoundFile("lit"))
        assertThat(waitFor { listener.aloud.of(work).first { it != Hearing.No(WhySilent.Format) } })
            .isEqualTo(Hearing.OnServer)
    }

    @Test
    fun `an odd file is no worse than a damaged one`() {
        assertThat(hearing(saved("odd.epub", epubOf("100% wool.xhtml")))).isEqualTo(Hearing.Yes)
        val cut = sample("alice.epub").let { it.copyOf(it.size / 2) }
        assertThat(hearing(saved("cut.epub", cut))).isEqualTo(Hearing.No(WhySilent.Damaged))
        assertThat(hearing(saved("cut.azw3", sample("alice.azw3").copyOf(3_000))))
            .isEqualTo(Hearing.No(WhySilent.Damaged))
    }

    @Test
    fun `what is about the book itself isn't asked of a server`() {
        val work = listener.book(saved("locked.epub", lockedByAdobe(sample("alice.epub"))))
        assertThat(settled(work)).isNotEqualTo(Hearing.OnServer)
        assertThat(settled(work)).isEqualTo(Hearing.No(WhySilent.Locked))
    }

    @Test
    fun `without a voice for the language a book is silent, unless a server has one`() {
        val text = saved("alice.epub", sample("alice.epub"))
        val alone = listener.book(text, language = "fr", source = "phone")
        assertThat(settled(alone)).isEqualTo(Hearing.No(WhySilent.NoVoice))
        val atHome = listener.book(text, language = "fr", title = "At home")
        assertThat(settled(atHome)).isEqualTo(Hearing.Yes)
        assertThat(settled(listener.book(text, title = "English", source = "phone"))).isEqualTo(Hearing.Yes)
    }

    @Test
    fun `nothing is said while the voices aren't known, so that a silent book doesn't seem to be heard`() {
        val work = listener.book(saved("alice.epub", sample("alice.epub")), language = "fr", source = "phone")
        listener.server.silent = true
        assertThat(settled(work)).isNull()
        val english = listener.book(FoundFile("epub"), title = "English", source = "phone")
        assertThat(settled(english)).isEqualTo(Hearing.Yes)
    }

    @Test
    fun `an online voice counts once the reader allows it`() {
        val french = PhoneVoice("fr-net", Locale.FRENCH, offline = false, quality = 300)
        listener.speech.all += french
        val work = listener.book(saved("alice.epub", sample("alice.epub")), language = "fr", source = "phone")
        assertThat(settled(work)).isEqualTo(Hearing.No(WhySilent.OnlineVoice))
        waitFor { listener.settings.set(Choices.AiOutside, true) }
        assertThat(settled(work)).isEqualTo(Hearing.Yes)
    }

    @Test
    fun `a server is asked about a damaged copy, whatever is beside it`() {
        val cut = saved("cut.epub", sample("alice.epub").copyOf(2_000))
        val work = listener.book(cut, saved("comic.cbz", sample("town.cbz")))
        assertThat(settled(work)).isEqualTo(Hearing.OnServer)
    }

    @Test
    fun `a file that is replaced is looked into again`() {
        val file = saved("book.azw3", lockedByAmazon(sample("alice.azw3")))
        val work = listener.book(file, source = "phone")
        assertThat(settled(work)).isEqualTo(Hearing.No(WhySilent.Locked))
        val other = saved("book.azw3", sample("town.azw3"))
        listener.book(other, source = "phone")
        assertThat(settled(work)).isEqualTo(Hearing.Yes)
    }

    @Test
    fun `a large file that would have to be copied isn't, only to look into it`() {
        val address = "content://books/large"
        var opened = 0
        shadowOf(listener.context.contentResolver).registerInputStreamSupplier(Uri.parse(address)) {
            opened++
            lockedByAmazon(sample("alice.azw3")).inputStream()
        }
        listener.server.opened = { Opened.Here(address) }
        val large = FoundFile("azw3", bytes = 400_000_000, saved = address)
        assertThat(hearing(large, source = "home")).isEqualTo(Hearing.Yes)
        assertThat(opened).isEqualTo(0)
        assertThat(hearing(large.copy(bytes = 400_000), source = "home")).isEqualTo(Hearing.No(WhySilent.Locked))
    }
}
