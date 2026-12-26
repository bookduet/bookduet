package org.bookduet.player.text.kindle

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.bookduet.file.CantOpen
import org.bookduet.file.Why
import org.bookduet.file.Opener
import org.bookduet.player.text.BookText
import org.bookduet.player.text.Epub
import org.bookduet.testing.lockedByAmazon
import org.bookduet.testing.sample
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The samples are calibre's conversions of an EPUB: `.azw3` of the newer kind, `.mobi` of the old one. */
@RunWith(RobolectricTestRunner::class)
class KindleTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun read(bytes: ByteArray) = readKindle(File(folder.root, "book").apply { writeBytes(bytes) }, null)

    private fun BookText.said() = chapters.flatMap { it.sentences }.map { it.text }

    @Test
    fun `both kinds are read from the first word to the last, without the list of chapters`() {
        listOf("alice.azw3", "alice.mobi").forEach { name ->
            val text = read(sample(name))
            assertWithMessage(name).that(text.language).isEqualTo(Locale.ENGLISH)
            assertWithMessage(name).that(text.chapters.map { it.title })
                .containsExactly("Down the Rabbit-Hole", "The Pool of Tears", "A Caucus-Race and a Long Tale").inOrder()
            assertWithMessage(name).that(text.said().first()).isEqualTo("Down the Rabbit-Hole")
            assertWithMessage(name).that(text.said().count { "Rabbit-Hole" in it }).isEqualTo(1)
            assertWithMessage(name).that(text.said().last()).endsWith("cross, and uncomfortable.")
        }
    }

    @Test
    fun `letters beyond English are whole`() {
        listOf("town.azw3", "town.mobi").forEach { name ->
            assertWithMessage(name).that(read(sample(name)).said().none { '\uFFFD' in it }).isTrue()
            assertWithMessage(name).that(read(sample(name)).said().any { "город затих" in it }).isTrue()
        }
    }

    /** The samples are made of `town.epub`, and nothing may be lost on the way. */
    @Test
    fun `it says what the EPUB says`() {
        val epub = File(folder.root, "town.epub").apply { writeBytes(sample("town.epub")) }
        val opener = Opener(ApplicationProvider.getApplicationContext())
        val same = runBlocking { opener.open(epub.path, "Town") }.use { Epub(it, null).read() }
        listOf("town.azw3", "town.mobi").forEach { name ->
            val text = read(sample(name))
            // The old kind doesn't tell a note from a paragraph.
            assertWithMessage(name).that(text.said() - "Фонари в этом городе газовые.").isEqualTo(same.said())
            assertWithMessage(name).that(text.chapters.map { it.title }).isEqualTo(same.chapters.map { it.title })
        }
    }

    @Test
    fun `a few sentences are enough to know that there are some`() {
        listOf("alice.azw3", "alice.mobi").forEach { name ->
            val file = File(folder.root, name).apply { writeBytes(sample(name)) }
            assertWithMessage(name).that(readKindle(file, null, most = 1).chapters).hasSize(1)
        }
    }

    @Test
    fun `a locked book says so`() {
        val problem = assertThrows(CantOpen::class.java) { read(lockedByAmazon(sample("alice.azw3"))) }
        assertThat(problem.why).isEqualTo(Why.Protected)
    }

    /** Whatever is wrong, it is an [IOException] that comes of it, and soon. */
    @Test(timeout = 60_000)
    fun `a damaged book is no worse than that`() {
        listOf("alice.azw3", "alice.mobi").forEach { name ->
            val whole = sample(name)
            val broken = (0 until whole.size step whole.size / 40).map { whole.copyOf(it) } +
                (0 until minOf(whole.size, 6000) step 7).map { at ->
                    whole.copyOf().also { it[at] = (it[at].toInt() xor 0xFF).toByte() }
                }
            broken.forEach { book ->
                try {
                    read(book)
                } catch (_: IOException) {
                    // As it should be.
                } catch (_: CantOpen) {
                    // It says that it is locked.
                }
            }
        }
    }

    /** An old book of [text] that isn't packed. */
    private fun old(text: String): ByteArray {
        val head = ByteBuffer.allocate(132).putShort(0, 1).putInt(28, 65001).putInt(36, 6)
        "MOBI".toByteArray().forEachIndexed { at, letter -> head.put(16 + at, letter) }
        val pages = text.toByteArray().toList().chunked(4096) { it.toByteArray() }
        head.putShort(8, pages.size.toShort())
        val records = listOf(head.array()) + pages
        val list = ByteBuffer.allocate(78 + records.size * 8).putShort(76, records.size.toShort())
        records.foldIndexed(list.capacity()) { index, at, record ->
            list.putInt(78 + index * 8, at)
            at + record.size
        }
        return records.fold(list.array()) { all, record -> all + record }
    }

    @Test(timeout = 20_000)
    fun `tags that never end hold nobody up`() {
        assertThat(read(old("<p>One.</p><mbp:pagebreak/><p>Two.</p>")).said()).containsExactly("One.", "Two.").inOrder()
        listOf("<pagebreak", "<a filepos=1", "<reference ").forEach { tag ->
            assertThat(read(old("<p>One.</p>" + tag.repeat(60_000))).said().first()).isEqualTo("One.")
        }
    }
}
