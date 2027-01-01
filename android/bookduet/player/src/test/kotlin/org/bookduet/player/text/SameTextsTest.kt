package org.bookduet.player.text

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.bookduet.file.Opener
import org.bookduet.player.SavedSentences
import org.bookduet.player.keyOf
import org.bookduet.player.text.kindle.readKindle
import org.bookduet.testing.sample
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Our server takes a book apart by the same rules, and its tests read the same file. */
@RunWith(RobolectricTestRunner::class)
class SameTextsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val rules = JSONObject(javaClass.getResource("/texts.json")!!.readText())

    private fun each(what: String) = rules.getJSONArray(what).let { all -> List(all.length(), all::getJSONObject) }

    private fun check(rule: JSONObject, text: BookText) {
        val told = text.chapters.map { JSONArray(listOf(it.title) + it.sentences.map(Sentence::text)) }
        assertWithMessage(rule.getString("of")).that(JSONArray(told).toString(1))
            .isEqualTo(rule.getJSONArray("chapters").toString(1))
        rule.optJSONArray("paragraphs")?.let { paragraphs ->
            assertThat(JSONArray(text.chapters.map { JSONArray(it.paragraphs()) }).toString(1))
                .isEqualTo(paragraphs.toString(1))
        }
    }

    @Test
    fun `both call a book the same`() {
        val names = rules.getJSONObject("names")
        val told = names.getJSONArray("chapters").let { all -> List(all.length(), all::getJSONArray) }
        val chapters = told.map { chapter ->
            val sentences = (1 until chapter.length()).map { Sentence(chapter.getString(it), null, null) }
            TextChapter(chapter.getString(0).takeUnless { chapter.isNull(0) }, sentences)
        }
        assertThat(keyOf(names.getString("voice"), chapters)).isEqualTo(names.getString("digest"))
        assertThat(SavedSentences.nameOf(names.getString("title"), names.getString("author")))
            .isEqualTo(names.getString("book"))
    }

    @Test
    fun `an FB2 has the same sentences on both`() = each("fb2").forEach {
        check(it, Fb2(null).read(it.getString("book").byteInputStream()))
    }

    @Test
    fun `an EPUB has the same sentences on both`() = each("epub").forEachIndexed { number, rule ->
        val files = rule.getJSONObject("files").let { all -> all.keys().asSequence().associateWith(all::getString) }
        val container = "<container><rootfiles><rootfile full-path=\"OPS/book.opf\"/></rootfiles></container>"
        val book = File(folder.root, "$number.epub")
        ZipOutputStream(book.outputStream()).use { zip ->
            (files + ("META-INF/container.xml" to container)).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
        val opener = Opener(ApplicationProvider.getApplicationContext())
        check(rule, runBlocking { opener.open(book.path, "Book") }.use { Epub(it, null).read() })
    }

    @Test
    fun `a Kindle book has the same sentences on both`() = each("kindle").forEach {
        val book = folder.newFile().apply { writeBytes(sample(it.getString("sample"))) }
        val chapters = readKindle(book, null).chapters
        assertWithMessage(it.getString("of")).that(keyOf("anna", chapters)).isEqualTo(it.getString("digest"))
        assertThat(JSONArray(chapters.map { chapter -> chapter.paragraphs().size }).toString())
            .isEqualTo(it.getJSONArray("paragraphs").toString())
    }
}
