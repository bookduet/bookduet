package org.bookduet.file

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import org.junit.Test

class PlainTextTest {
    @Test
    fun `a chapter names itself, and a sentence that begins with such a word doesn't`() {
        val titles = listOf(
            "Глава 1", "ГЛАВА ПЕРВАЯ", "Глава вторая", "Глава вторая. Утро в городе", "Пролог", "Часть I",
            "Chapter One: The Boy Who Lived", "Prologue", "Part 2", "CHAPTER XII", "Глава\u00A03", "Эпилог. Снег",
            "Глава двадцать первая", "Глава двадцать первая. Утро", "Chapter twenty one", "Chapter twenty-one"
        )
        titles.forEach { assertWithMessage(it).that(isChapterTitle(it)).isTrue() }
        val others = listOf(
            "", " ", "Часть людей ушла домой.", "Part of the town was dark", "part 2 of it was", "Partly",
            "The Chapter",
            "Chapter 1 " + "is long".repeat(20)
        )
        others.forEach { assertWithMessage(it).that(isChapterTitle(it)).isFalse() }
    }

    /** The page counts places by section, and a reader has notes at such places. */
    @Test
    fun `a new section starts wherever one did before`() {
        val from = File.createTempFile("book", ".txt")
        from.writeText("Глава 1\nСнег.\nЧасть людей ушла домой.\nНочь.")
        val to = File.createTempFile("book", ".fb2")
        fictionBookOf(from, "Город", to)
        assertThat(to.readText()).contains(
            "<section><title><p>Глава 1</p></title><p>Снег.</p></section>" +
                "<section><p>Часть людей ушла домой.</p><p>Ночь.</p></section>"
        )
    }
}
