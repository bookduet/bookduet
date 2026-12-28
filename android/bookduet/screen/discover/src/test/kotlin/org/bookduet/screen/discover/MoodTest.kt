package org.bookduet.screen.discover

import com.google.common.truth.Truth.assertThat
import org.bookduet.server.KnownBook
import org.bookduet.server.Suggestions
import org.bookduet.server.Suggestions.Kind
import org.bookduet.suggestions.Known
import org.junit.Test

/** What a search shows for words that say what one is in the mood for. */
class MoodTest {
    private fun row(id: String, vararg books: String, kind: Kind = Kind.Genre) =
        Suggestions.Row(id, kind, books = books.map { KnownBook(it, it, "Leo") })

    @Test
    fun `only the genres that were asked for count, and first what is in most of them`() {
        val rows = listOf(
            row("pick", "Known to all", kind = Kind.Pick),
            row("genre:horror", "Ghosts", "A funny ghost"),
            row("genre:humour", "Jokes", "A funny ghost"),
            row("genre:crime", "A murder")
        )
        val asked = Suggestions(rows, listOf("horror", "humour"))
        assertThat(asked.asAsked().map { it.key }).containsExactly("A funny ghost", "Ghosts", "Jokes").inOrder()
        assertThat(Suggestions(rows).asAsked()).isEmpty()
    }

    @Test
    fun `the genres take turns`() {
        val rows = listOf(row("genre:horror", "H1", "H2", "H3"), row("genre:crime", "C1", "C2"))
        val asked = Suggestions(rows, listOf("horror", "crime")).asAsked()
        assertThat(asked.map { it.key }).containsExactly("H1", "C1", "H2", "C2", "H3").inOrder()
    }
}
