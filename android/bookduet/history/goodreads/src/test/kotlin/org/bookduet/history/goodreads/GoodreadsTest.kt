package org.bookduet.history.goodreads

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test

class GoodreadsTest {

    private fun file(name: String) = HistoryFile(name) { javaClass.getResourceAsStream("/$name")!! }

    @Test
    fun `reads an export`() {
        assertThat(Goodreads().read(file("goodreads.csv"))).containsExactly(
            FoundPast(
                "Gideon the Ninth",
                "Tamsyn Muir",
                "9781250313195",
                "The Locked Tomb",
                finishedOn = LocalDate.of(2025, 5, 3),
                stars = 4.0,
                kinds = listOf("")
            ),
            FoundPast(
                "Мастер и Маргарита",
                "Михаил Булгаков",
                finished = true,
                kinds = listOf("classics", "favourites")
            ),
            FoundPast("The Gruffalo", "Julia Donaldson", finished = true, kinds = listOf("childrens books")),
            FoundPast("Emma", "Jane Austen", opened = true, kinds = listOf("currently reading")),
            FoundPast("Dune", "Frank Herbert", kinds = listOf("to read")),
            FoundPast("Ulysses", "James Joyce", opened = true, stars = 2.5, kinds = listOf("gave up"))
        ).inOrder()
    }

    @Test
    fun `leaves other tables alone`() {
        assertThat(Goodreads().read(HistoryFile("a.csv") { "Title,Author\nEmma,Austen".byteInputStream() })).isNull()
    }
}
