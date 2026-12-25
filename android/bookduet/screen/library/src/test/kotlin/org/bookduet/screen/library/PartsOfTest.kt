package org.bookduet.screen.library

import com.google.common.truth.Truth.assertThat
import org.bookduet.server.KnownBook
import org.junit.Test

class PartsOfTest {
    private val yours = listOf(book(1, "Девять принцев Амбера", number = 1.0), book(2, "Notes"))

    private fun known(title: String, number: Double?) = KnownBook(title, title, "Roger Zelazny", number = number)

    private fun titles(known: List<KnownBook>, same: Map<Int, Long> = emptyMap()) =
        partsOf(yours, known, same).map { it.yours?.work?.title ?: it.known?.title }

    @Test
    fun `without a server the reader's own books are the series`() {
        assertThat(titles(emptyList())).containsExactly("Девять принцев Амбера", "Notes").inOrder()
    }

    @Test
    fun `a part in another language is not missing`() {
        assertThat(titles(listOf(known("Nine Princes in Amber", 1.0), known("The Guns of Avalon", 2.0))))
            .containsExactly("Девять принцев Амбера", "The Guns of Avalon", "Notes").inOrder()
    }

    @Test
    fun `a book without a number is known by its title`() {
        assertThat(titles(listOf(known("Notes", null)), same = mapOf(0 to 2L)))
            .containsExactly("Девять принцев Амбера", "Notes").inOrder()
    }
}
