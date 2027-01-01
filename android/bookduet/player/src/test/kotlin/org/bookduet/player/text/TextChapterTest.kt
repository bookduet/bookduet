package org.bookduet.player.text

import com.google.common.truth.Truth.assertThat
import org.bookduet.sources.Narration.Placed
import org.junit.Test

class TextChapterTest {
    private fun chapter(vararg paragraphs: List<String>) = TextChapter(
        null,
        paragraphs.flatMap { all ->
            all.mapIndexed { index, text -> Sentence(text, null, null, isLastOfParagraph = index == all.lastIndex) }
        }
    )

    @Test
    fun `a voice is told the paragraph of each sentence and what comes after it`() {
        val chapter = chapter(listOf("One.", "Two."), listOf("Three."))
        assertThat(chapter.paragraphs()).containsExactly(2, 1).inOrder()
        assertThat(chapter.placed()).containsExactly(
            Placed("One.", listOf("One.", "Two."), 0, "Three."),
            Placed("Two.", listOf("One.", "Two."), 1, "Three."),
            Placed("Three.", listOf("Three."), 0, null)
        ).inOrder()
        assertThat(chapter().placed()).isEmpty()
    }

    @Test
    fun `a sentence was taken apart at some names before`() {
        fun older(said: String, vararg there: String) = olderSentences(said, there.toSet()::contains)
        assertThat(older("Mr. Holmes met Dr. J. Watson.", "Mr.", "Holmes met Dr.", "J.", "Watson."))
            .containsExactly("Mr.", "Holmes met Dr.", "J.", "Watson.").inOrder()
        // Before a small letter it wasn't.
        assertThat(older("Mr. Holmes met Dr. de Vries.", "Mr.", "Holmes met Dr. de Vries."))
            .containsExactly("Mr.", "Holmes met Dr. de Vries.").inOrder()
        assertThat(older("He sat.", "He sat.")).containsExactly("He sat.")
        assertThat(older("Mr. Holmes sat.", "Mr.")).isNull()
    }

    @Test
    fun `of a very long paragraph it is told a part`() {
        val long = List(251) { "$it." }
        val placed = chapter(long).placed()
        assertThat(placed.map { it.text }).isEqualTo(long)
        assertThat(placed[100]).isEqualTo(Placed("100.", long.subList(100, 200), 0, "200."))
        assertThat(placed[250]).isEqualTo(Placed("250.", long.subList(200, 251), 50, null))
    }
}
