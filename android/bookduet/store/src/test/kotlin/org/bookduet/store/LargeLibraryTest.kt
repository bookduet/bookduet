package org.bookduet.store

import android.content.Context
import androidx.paging.PagingSource
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The reader's real library has 155,000 books. A phone is several times slower than the machine of this test. */
@RunWith(RobolectricTestRunner::class)
class LargeLibraryTest {

    @Test
    fun `155,000 books can be searched and scrolled`() = runTest {
        val database = DuetDatabase.open(ApplicationProvider.getApplicationContext<Context>())
        val books = database.books()
        val filled = millis { generated().chunked(1_000).forEach { books.add("calibre", it, now = 1) } }
        println("Filled in $filled ms")

        // "Книга" is in every title: nothing a reader types can match more.
        listOf("а", "вой", "толст", "толстой война", "книга", "книга 154999").forEach { text ->
            val taken = List(5) { millis { books.search(text) } }.min()
            println("\"$text\": $taken ms")
            assertWithMessage("books with \"$text\"").that(books.search(text)).isNotEmpty()
            assertWithMessage("milliseconds to find \"$text\"").that(taken).isLessThan(MostMillis)
        }
        ShelfQuery.Order.entries.forEach { order ->
            val list = books.shelf(ShelfQuery.of(order))
            val taken = millis { list.load(PagingSource.LoadParams.Refresh(150_000, 60, true)) }
            println("Page 2,500 by $order: $taken ms")
            assertWithMessage("milliseconds to jump to the end of a list").that(taken).isLessThan(MostMillis)
        }
        assertWithMessage(
            "milliseconds for the series"
        ).that(millis { firstOf(books.series("")) }).isLessThan(MostMillis)
        assertWithMessage(
            "milliseconds for the authors"
        ).that(millis { firstOf(books.authors("")) }).isLessThan(MostMillis)
        // 3 is a search in the index of words; 0 would be reading them all.
        assertWithMessage("the plan of a search").that(plan(database, Books.Search)).contains("VIRTUAL TABLE INDEX 3:")
        database.close()
    }

    private suspend fun <T : Any> firstOf(list: PagingSource<Int, T>) =
        list.load(PagingSource.LoadParams.Refresh(null, 60, true))

    /** How SQLite answers a question. Time alone wouldn't tell: this machine is fast enough to read every book. */
    private fun plan(database: DuetDatabase, question: String): String =
        database.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN $question").use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getString(rows.getColumnIndexOrThrow("detail")) else null }
                .joinToString("\n")
        }

    private suspend fun millis(what: suspend () -> Unit): Long = measureNanoTime { what() } / 1_000_000

    private fun generated(): Sequence<FoundBook> {
        val random = Random(1)
        val files = listOf(FoundFile("fb2"))
        val words = List(20_000) { List(random.nextInt(3, 10)) { ('а'..'я').random(random) }.joinToString("") }
        fun some(count: Int) = List(count) { words[(random.nextDouble().let { it * it } * words.size).toInt()] }
        return generateSequence(0) { it + 1 }.take(155_000).map { number ->
            val author = if (number % 500 == 0) "Лев Толстой" else some(2).joinToString(" ")
            val title = if (number % 5_000 == 0) "Война и мир" else some(random.nextInt(1, 6)).joinToString(" ")
            FoundBook("$number", "$title. Книга $number", author, files, series = some(1).single())
        }
    }

    private companion object {
        const val MostMillis = 200L
    }
}
