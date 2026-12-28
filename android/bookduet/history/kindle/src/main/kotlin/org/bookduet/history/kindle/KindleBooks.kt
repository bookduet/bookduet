package org.bookduet.history.kindle

import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.book

/** Every book of the file, by what Amazon calls it, and what they tell about each other. */
internal class KindleBooks {
    private val books = mutableMapOf<String, KindleBook>()
    val time = KindleTime()

    fun book(asin: String): KindleBook = books.book(asin, ::KindleBook)

    fun isEmpty() = books.isEmpty() && time.isEmpty()

    fun toFound(): List<FoundPast> {
        time.sittings().forEach { (asin, sittings) -> book(asin).sittings = sittings }
        books.values.filter { it.series != null }.groupBy { it.series }.values.forEach {
            nameAuthors(it)
            finishThoseBefore(it)
        }
        return books.values.filter { it.isRead || it.bought }.map { it.toFound() }
    }

    /** What was borrowed has no author in any table, but the others of its series may. */
    private fun nameAuthors(series: List<KindleBook>) {
        val author = series.map { it.author }.filter { it.isNotEmpty() }.distinct().singleOrNull() ?: return
        series.forEach { it.by(author, lastFirst = false) }
    }

    /**
     * Kindle marks a book as read only when its very last page was turned. Who read a book and went on to the next one
     * of the series has finished it all the same: on the day they went on, or when they last read it before that.
     */
    private fun finishThoseBefore(series: List<KindleBook>) {
        val byNumber = series.filter { it.number != null }.groupBy { it.number }
        series.filter { !it.finished && it.minutes >= Read }.forEach { book ->
            val first = book.firstDay ?: return@forEach
            val next = book.number?.let { byNumber[it + 1] }.orEmpty().filter { it.finished || it.minutes >= Begun }
                .mapNotNull { it.firstDay }.filter { it >= first }.minOrNull() ?: return@forEach
            book.finished(minOf(next, book.lastDay ?: next))
        }
    }

    private companion object {
        /** In minutes: less than this is a look into a book. */
        const val Read = 15
        const val Begun = 10
    }
}
