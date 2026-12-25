package org.bookduet.history.goodreads

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Row
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf
import org.bookduet.library.history.readTable
import org.bookduet.library.history.starsOf
import org.bookduet.library.history.titleAndSeries

/** The file from "Import and export" on goodreads.com. */
@ContributesIntoSet(AppScope::class)
@Inject
class Goodreads : HistoryFormat {
    override val id = "goodreads"
    override val name = R.string.goodreads

    override fun read(file: HistoryFile): List<FoundPast>? = file.readTable("Title", "Author", "Exclusive Shelf") {
        it.book()
    }

    private fun Row.book(): FoundPast {
        val (title, series) = titleAndSeries(this["Title"])
        val shelf = this["Exclusive Shelf"]
        val finishedOn = dayOf(this["Date Read"], dayFirst = false)
        val finished = shelf == "read" || finishedOn != null
        return FoundPast(
            title = title,
            author = this["Author"],
            isbn = isbnOf(this["ISBN13"]) ?: isbnOf(this["ISBN"]),
            series = series,
            finishedOn = finishedOn,
            finished = finished,
            // Readers make shelves of their own for books they gave up.
            opened = finished || shelf != "to-read",
            stars = starsOf(this["My Rating"]),
            kinds = this["Bookshelves"].split(',').map { it.trim().replace('-', ' ') }
        )
    }
}
