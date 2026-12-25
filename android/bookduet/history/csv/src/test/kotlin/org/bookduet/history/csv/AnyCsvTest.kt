package org.bookduet.history.csv

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.bookduet.library.history.Columns
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test

class AnyCsvTest {

    private fun file(text: String) = HistoryFile("books.csv") { text.byteInputStream() }

    private val books = file(
        "Name;Writer;Stars;Date\nDracula;Bram Stoker;8;03/05/2025\nЧайка;Чехов;4;13/05/2025\nEmma;;;"
    )

    @Test
    fun `guesses which column is what`() {
        val look = AnyCsv().look(books)!!
        assertThat(look.columns).containsExactly("Name", "Writer", "Stars", "Date").inOrder()
        assertThat(look.rows).isEqualTo(3)
        assertThat(look.first).containsExactly("Dracula", "Bram Stoker", "8", "03/05/2025").inOrder()
        assertThat(look.guess).isEqualTo(Columns(0, 1, 2, outOf = 10, finished = 3, dayFirst = true))
        assertThat(look.scales).containsExactly(2, listOf(10, 100))
        assertThat(look.eitherOrder).isEmpty()
    }

    @Test
    fun `reads it as the reader says`() {
        assertThat(AnyCsv().read(books, Columns(0, 1, 2, 10, 3))).containsExactly(
            FoundPast("Dracula", "Bram Stoker", finishedOn = LocalDate.of(2025, 5, 3), stars = 4.0),
            FoundPast("Чайка", "Чехов", finishedOn = LocalDate.of(2025, 5, 13), stars = 2.0),
            FoundPast("Emma", "", finished = true)
        ).inOrder()
        assertThat(AnyCsv().read(books, Columns(1)).map { it.title }).containsExactly("Bram Stoker", "Чехов")
    }

    @Test
    fun `asks for the order of days only when both are possible`() {
        assertThat(AnyCsv().look(file("Title,Date read\nEmma,3/5/2025\n"))!!.eitherOrder).containsExactly(1)
        assertThat(AnyCsv().look(file("Title,Date read\nEmma,3.5.2025\n"))!!.eitherOrder).isEmpty()
        assertThat(AnyCsv().look(file("Title,Date read\nEmma,5/13/2025\n"))!!.guess.dayFirst).isFalse()
    }

    @Test
    fun `guesses in Russian, and without any names it knows`() {
        assertThat(AnyCsv().look(file("Автор,Название,Моя оценка,Дата прочтения\nЧехов,Чайка,5,3 мая 2025"))!!.guess)
            .isEqualTo(Columns(1, 0, 2, 5, 3))
        assertThat(AnyCsv().look(file("№,Что\n1,Чайка"))!!.guess).isEqualTo(Columns(1))
    }

    @Test
    fun `a table without a row is none`() {
        assertThat(AnyCsv().look(file("Title,Author"))).isNull()
        assertThat(AnyCsv().look(file(""))).isNull()
    }
}
