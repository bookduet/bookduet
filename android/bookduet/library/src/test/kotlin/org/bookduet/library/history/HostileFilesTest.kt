package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import java.io.InputStream
import kotlin.system.measureTimeMillis
import org.junit.Assert.assertThrows
import org.junit.Test

/** Small files that unpack to far more than a phone has room or time for. */
class HostileFilesTest {

    private fun endless(row: (Int) -> String) = object : InputStream() {
        private var number = 0
        private var now = "Title,Author\n".toByteArray()
        private var at = 0

        override fun read(): Int {
            if (at == now.size) {
                now = row(number++).toByteArray()
                at = 0
            }
            return now[at++].toInt()
        }
    }

    private fun book(row: Row) = FoundPast(row["Title"], row["Author"])

    @Test
    fun `a title and an author are never longer than any real one`() {
        val long = "x".repeat(19_000)
        val book = HistoryFile("a") { "Title,Author\n$long,$long".byteInputStream() }.readTable("Title", book = ::book)
        assertThat(book!!.single().let { it.title.length to it.author.length }).isEqualTo(500 to 500)
        assertThat(titleAndSeries(long).first).hasLength(500)
        assertThat(authorOf(long)).hasLength(500)
    }

    @Test
    fun `reading stops at more books than anybody read`() {
        val file = HistoryFile("a") { endless { "Book $it,Somebody\n" } }
        assertThrows(HistoryProblem.TooLarge::class.java) { file.readTable("Title", book = ::book) }
        val books = mutableMapOf<String, Int>()
        assertThrows(HistoryProblem.TooLarge::class.java) { repeat(60_000) { books.book("$it") { 0 } } }
    }

    @Test
    fun `a title of spaces and brackets takes no time`() {
        listOf(" ", "(", "( ", "(a #", "[a ", "( Edition").forEach { part ->
            val title = "A" + part.repeat(19_000 / part.length)
            val _ = titleAndSeries(title)
            // Going back at every letter would take far longer.
            assertThat(measureTimeMillis { repeat(100) { val _ = titleAndSeries(title) } }).isLessThan(2_000)
        }
    }
}
