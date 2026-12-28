package org.bookduet.history.kindle

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.FoundSitting
import org.bookduet.library.history.Row
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.numberInSeries
import org.bookduet.library.history.titleAndSeries

/** One book, put together from many tables, in whatever order these come. */
internal class KindleBook {
    var bought = false
        private set
    var author = ""
        private set
    private var name = ""
    private var its: String? = null
    private val genres = mutableSetOf<String>()
    private var finishedOn: LocalDate? = null
    var finished = false
        private set

    /** When it was read and heard. Known only when all tables are read. */
    var sittings: List<FoundSitting> = emptyList()

    val minutes: Int get() = (sittings.sumOf { it.millis } / MinuteMillis).toInt()
    val isRead: Boolean get() = finished || minutes > 0
    val firstDay: LocalDate? get() = sittings.minOfOrNull { it.startedAt }?.let(::dayOf)
    val lastDay: LocalDate? get() = sittings.maxOfOrNull { it.startedAt }?.let(::dayOf)

    /** The title names it as the devices do, and only that has the number. */
    val series: String? get() = titleAndSeries(name).second ?: its
    val number: Int? get() = numberInSeries(name)

    /** Some tables cut long names off. */
    fun named(name: String) = apply {
        if (this.name.isEmpty() || name.length > this.name.length && name.startsWith(this.name)) this.name = name
    }

    fun by(name: String, lastFirst: Boolean) = apply {
        if (author.isEmpty()) author = authorOf(name, lastFirst)
    }

    fun about(row: Row) {
        by(row["Author Name"], lastFirst = false)
        by(row["Sortable Author Name"], lastFirst = true)
        if (its == null) its = row["Series Title"].replace(SeriesNumber, "").replace(TheLast, "$2 $1").ifEmpty { null }
        row["Genre"].takeIf { it.isNotEmpty() && genres.size < MostGenres }
            ?.let { genres += it.take(LongestGenre) }
        if (row["Ownership Type"].contains("Purchase", ignoreCase = true)) bought = true
    }

    fun finished(day: LocalDate?) {
        finished = true
        finishedOn = listOfNotNull(finishedOn, day).maxOrNull()
    }

    fun owned(purchase: Boolean) {
        bought = bought || purchase
    }

    fun toFound() = FoundPast(
        title = titleAndSeries(name).first,
        author = author,
        series = series,
        startedOn = firstDay.takeIf { isRead },
        finishedOn = finishedOn,
        finished = finished,
        opened = isRead,
        minutes = minutes.takeIf { it > 0 },
        // Half of all books are "Literature & Fiction".
        genres = genres.sortedBy { it.contains("Fiction") && it.contains("Literature") },
        sittings = sittings.takeIf { minutes > 0 }.orEmpty()
    )

    private fun dayOf(moment: Long) = Instant.ofEpochMilli(moment).atOffset(ZoneOffset.UTC).toLocalDate()

    private companion object {
        const val MostGenres = 10
        const val LongestGenre = 100
        const val MinuteMillis = 60_000L

        /** What Amazon calls the series, behind its name: "Lord of the Rings B0D6W6C3SM". */
        val SeriesNumber = Regex("\\s+B0[A-Z0-9]{8}$")
        val TheLast = Regex("^(.+), (The|A|An)$")
    }
}
