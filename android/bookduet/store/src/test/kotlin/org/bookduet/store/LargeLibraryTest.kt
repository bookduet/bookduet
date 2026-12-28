package org.bookduet.store

import android.content.Context
import androidx.paging.PagingSource
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The reader's real library has 155,000 books. A phone is several times slower than the machine of this test. */
@RunWith(RobolectricTestRunner::class)
class LargeLibraryTest {

    @Test
    fun `155,000 books can be searched and scrolled`() = runTest(timeout = 10.minutes) {
        val database = DuetDatabase.open(ApplicationProvider.getApplicationContext<Context>())
        val books = database.books()
        val filled = millis { generated().chunked(1_000).forEach { books.add("calibre", it, now = 1) } }
        println("Filled in $filled ms")

        // "Книга" is in every title: nothing a reader types can match more.
        listOf("а", "вой", "толст", "толстой война", "книга", "книга 154999").forEach { text ->
            val taken = quickest { books.search(text) }
            println("\"$text\": $taken ms")
            assertWithMessage("books with \"$text\"").that(books.search(text)).isNotEmpty()
            assertWithMessage("milliseconds to find \"$text\"").that(taken).isLessThan(MostMillis)
        }
        ShelfQuery.Order.entries.forEach { order ->
            val list = books.shelf(ShelfQuery.of(order))
            val taken = quickest { list.load(PagingSource.LoadParams.Refresh(150_000, 60, true)) }
            println("Page 2,500 by $order: $taken ms")
            assertWithMessage("milliseconds to jump to the end of a list").that(taken).isLessThan(MostMillis)
        }
        val closest = books.shelf(ShelfQuery.of(ShelfQuery.Order.Closest, "книга 154"))
        val sorted = quickest { firstOf(closest) }
        println("A thousand books, the closest first: $sorted ms")
        assertWithMessage("milliseconds to sort a thousand").that(sorted).isLessThan(MostMillis)
        mapOf(
            "the series" to suspend { firstOf(books.series(null)) },
            "the authors" to suspend { firstOf(books.authors("")) },
            "a series by name" to suspend { firstOf(books.series(ShelfQuery.wordsOf("война"))) }
        ).forEach { (what, ask) ->
            val taken = quickest { val _ = ask() }
            println("$what: $taken ms")
            assertWithMessage("milliseconds for $what").that(taken).isLessThan(MostMillis)
        }
        val all = quickest { firstOf(books.series(ShelfQuery.wordsOf("книга"))) }
        assertWithMessage("milliseconds for a word that every book has").that(all).isLessThan(MostMillis * 2)
        val nexts = database.nexts()
        val genres = listOf("Genre 1", "Genre 2", "Genre 3", "Genre 40", "Genre 299")
        assertThat(nexts.nearest(genres.associateWith { 1.0 }, 200)).hasSize(200)
        val near = quickest {
            nexts.countGenres(genres)
            nexts.nearest(genres.associateWith { 1.0 }, 200)
        }
        println("Books with five genres: $near ms")
        assertWithMessage("milliseconds to find books with the same genres").that(near).isLessThan(MostMillis * 2)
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

    /** The best of five: a busy computer makes some of them slow, never all of them fast. */
    private suspend fun quickest(what: suspend () -> Unit): Long = List(5) { millis(what) }.min()

    private suspend fun millis(what: suspend () -> Unit): Long = measureNanoTime { what() } / 1_000_000

    private fun generated(): Sequence<FoundBook> {
        val random = Random(1)
        val files = listOf(FoundFile("fb2"))
        val words = List(20_000) { List(random.nextInt(3, 10)) { ('а'..'я').random(random) }.joinToString("") }
        fun some(count: Int) = List(count) { words[(random.nextDouble().let { it * it } * words.size).toInt()] }
        return generateSequence(0) { it + 1 }.take(155_000).map { number ->
            val author = if (number % 500 == 0) "Лев Толстой" else some(2).joinToString(" ")
            val title = if (number % 5_000 == 0) "Война и мир" else some(random.nextInt(1, 6)).joinToString(" ")
            val genres = List(3) { "Genre ${(random.nextDouble().let { it * it } * 300).toInt()}" }.distinct()
            val about = some(60).joinToString(" ")
            FoundBook(
                "$number",
                "$title. Книга $number",
                author,
                files,
                series = some(1).single(),
                about = about,
                genres = genres
            )
        }
    }

    private companion object {
        /** GitHub's machines are several times slower than ours, and say so. */
        val MostMillis = if (System.getenv("CI") == null) 200L else 800L
    }
}
