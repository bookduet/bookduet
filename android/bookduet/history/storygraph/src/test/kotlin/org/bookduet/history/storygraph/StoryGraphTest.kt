package org.bookduet.history.storygraph

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test

class StoryGraphTest {

    @Test
    fun `reads an export`() {
        val file = HistoryFile("a.csv") { javaClass.getResourceAsStream("/storygraph.csv")!! }
        assertThat(StoryGraph().read(file)).containsExactly(
            FoundPast(
                "Always Coming Home",
                "Ursula K. Le Guin",
                "9780520227354",
                startedOn = LocalDate.of(2025, 4, 21),
                finishedOn = LocalDate.of(2025, 5, 3),
                stars = 4.25,
                kinds = listOf("")
            ),
            FoundPast("Белая гвардия", "Михаил Булгаков", opened = true, kinds = listOf("classics")),
            FoundPast("Dune", "Frank Herbert", kinds = listOf("")),
            FoundPast(
                "Ulysses",
                "James Joyce",
                startedOn = LocalDate.of(2022, 1, 1),
                opened = true,
                stars = 1.0,
                kinds = listOf("")
            )
        ).inOrder()
    }

    @Test
    fun `leaves other tables alone`() {
        assertThat(StoryGraph().read(HistoryFile("a.csv") { "Title,Author\nEmma,Austen".byteInputStream() })).isNull()
    }
}
