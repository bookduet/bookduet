package org.bookduet.history.storygraph

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Row
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf
import org.bookduet.library.history.readTable
import org.bookduet.library.history.starsOf
import org.bookduet.library.history.titleAndSeries

/** The file from "Manage your data" on app.thestorygraph.com. */
@ContributesIntoSet(AppScope::class)
@Inject
class StoryGraph : HistoryFormat {
    override val id = "storygraph"
    override val name = R.string.storygraph

    override fun read(file: HistoryFile): List<FoundPast>? =
        file.readTable("Title", "Authors", "Read Status") { it.book() }

    private fun Row.book(): FoundPast {
        val (title, series) = titleAndSeries(this["Title"])
        val status = this["Read Status"]
        // "2021/05/10-2021/05/15, 2023/01/02-2023/01/09"
        val first = this["Dates Read"].split(',').first().split('-').first()
        return FoundPast(
            title = title,
            author = authorOf(this["Authors"]),
            isbn = isbnOf(this["ISBN/UID"]),
            series = series,
            startedOn = dayOf(first),
            finishedOn = if (status == "read") dayOf(this["Last Date Read"]) else null,
            finished = status == "read",
            opened = status != "to-read",
            stars = starsOf(this["Star Rating"]),
            kinds = this["Tags"].split(',').map { it.trim() }
        )
    }
}
