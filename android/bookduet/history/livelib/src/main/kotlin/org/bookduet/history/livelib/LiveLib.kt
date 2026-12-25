package org.bookduet.history.livelib

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.ProfileSite
import org.bookduet.library.history.Row
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.isbnOf
import org.bookduet.library.history.readTable
import org.bookduet.library.history.starsOf
import org.bookduet.library.history.titleAndSeries

private const val Best = 10

/**
 * Tables of a reader's own shelf, as livelib-exporter and LivelibExport write them. The site has no export, and point
 * 3.2.11 of its terms (livelib.ru/agreement) forbids apps to read its pages, so this never does.
 */
@ContributesIntoSet(AppScope::class, binding = binding<HistoryFormat>())
@Inject
class LiveLib : HistoryFormat, ProfileSite {
    override val id = "livelib"
    override val name = R.string.livelib
    override val site: ProfileSite get() = this
    override val open = false
    override val about = R.string.livelib_about

    override fun read(file: HistoryFile): List<FoundPast>? =
        file.readTable("livelib_book_id", "title", "authors") { it.exported() }
            ?: file.readTable("ID", "Author", "Title", "ISBN", "My Rating", "Date Added") { it.kept() }

    private fun Row.exported(): FoundPast {
        val (title, series) = titleAndSeries(this["title"])
        val onlyDay = this["date_precision"].ifEmpty { "day" } == "day"
        return FoundPast(
            title = title,
            author = authorOf(this["authors"]),
            series = series,
            finishedOn = if (onlyDay) dayOf(this["read_date"]) else null,
            finished = true,
            stars = starsOf(this["rating_10"], Best) ?: starsOf(this["rating_5"])
        )
    }

    private fun Row.kept(): FoundPast {
        val (title, series) = titleAndSeries(this["Title"])
        return FoundPast(
            title,
            authorOf(this["Author"]),
            isbnOf(this["ISBN"]),
            series,
            finished = true,
            stars = starsOf(this["My Rating"])
        )
    }

    override suspend fun find(name: String): ProfileSite.Profile? = null

    override suspend fun read(profile: ProfileSite.Profile, soFar: (Int) -> Unit): List<FoundPast> = emptyList()
}
