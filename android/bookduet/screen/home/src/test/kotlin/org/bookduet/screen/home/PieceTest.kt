package org.bookduet.screen.home

import com.google.common.truth.Truth.assertThat
import org.bookduet.library.ShelfBook
import org.bookduet.store.Work
import org.bookduet.suggestions.toSuggestion
import org.junit.Test

class PieceTest {
    private fun book(id: Long) = ShelfBook(Work(id, "Book $id", "Leo", addedAt = 0), emptyList(), null)
    private fun row(vararg ids: Long) = Piece.Row(HomePart.Loved, ids.map { book(it).toSuggestion() })
    private fun Piece.ids() = (this as Piece.Row).books.map { it.yours!!.work.id }

    @Test
    fun `what is in sight above isn't in the rows below`() {
        val pieces = listOf(Piece.GoOn(book(1), null, listOf(book(2))), row(1, 2, 3, 4, 5, 6, 7), row(3, 7, 8, 9, 10))
        val once = pieces.eachOnce()
        assertThat(once[1].ids()).containsExactly(3L, 4L, 5L, 6L, 7L).inOrder()
        // The 7 is out of sight in the row above.
        assertThat(once[2].ids()).containsExactly(7L, 8L, 9L, 10L).inOrder()
    }

    @Test
    fun `a row that would be left almost empty stays as it is`() {
        val once = listOf(row(1, 2, 3, 4, 5), row(1, 2, 3, 6)).eachOnce()
        assertThat(once[1].ids()).containsExactly(1L, 2L, 3L, 6L).inOrder()
    }

    @Test
    fun `what is on the phone is all there, also what the reader is in`() {
        val saved = row(1, 2, 3, 4, 5).copy(part = HomePart.Saved)
        assertThat(listOf(Piece.GoOn(book(1), null), saved).eachOnce()[1]).isEqualTo(saved)
    }

    @Test
    fun `the parts are written down and read again, without those that no longer exist`() {
        val parts = listOf(HomePart.Passage, HomePart.Continue)
        assertThat(HomePart.Chosen.read(HomePart.Chosen.write(parts))).isEqualTo(parts)
        assertThat(HomePart.Chosen.read("Passage Horoscope Continue Passage")).isEqualTo(parts)
        assertThat(HomePart.Chosen.read("")).isEmpty()
    }

    @Test
    fun `a part moves by steps and not beyond the ends`() {
        val parts = listOf(HomePart.Continue, HomePart.Week, HomePart.Pick)
        assertThat(parts.moved(HomePart.Continue, 1)).containsExactly(HomePart.Week, HomePart.Continue, HomePart.Pick)
            .inOrder()
        assertThat(parts.moved(HomePart.Pick, -2)).containsExactly(HomePart.Pick, HomePart.Continue, HomePart.Week)
            .inOrder()
        assertThat(parts.moved(HomePart.Pick, 1)).isEqualTo(parts)
    }
}
