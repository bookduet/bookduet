package org.bookduet.history.audible

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.io.InputStream
import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Row
import org.bookduet.library.history.Sheet
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.book
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.eachFile
import org.bookduet.library.history.sheet
import org.bookduet.library.history.starsOf
import org.bookduet.library.history.titleAndSeries

private const val SecondMillis = 1_000L
private const val MinuteMillis = 60 * SecondMillis
/** A day with its hour, or a number. */
private const val LongestMoment = 30
private const val ShortestStretch = 10 * SecondMillis
private const val ShortestBook = 5 * MinuteMillis

/** The credits are never heard to the end. */
private const val AsGoodAsTheEnd = 0.95
private val Part = Regex("(?:,| -|:)? Part \\d+$")

/** The Audible part of the file Amazon sends: the library and every stretch of listening. A library.csv also does. */
@ContributesIntoSet(AppScope::class)
@Inject
class Audible : HistoryFormat {
    override val id = "audible"
    override val name = R.string.audible
    override val buys = true

    override fun read(file: HistoryFile): List<FoundPast>? {
        val books = mutableMapOf<String, Heard>()
        file.eachFile { path, content -> if (path.endsWith(".csv", ignoreCase = true)) read(content, books) }
        return books.values.filter { it.title.isNotEmpty() && it.length !in 1..<ShortestBook }.map { it.toFound() }
            .takeIf { books.isNotEmpty() }
    }

    /** By their columns: the names of the files change every few years. */
    private fun read(content: InputStream, books: MutableMap<String, Heard>) {
        val sheet = content.sheet() ?: return
        fun book(row: Row) = row["ASIN"].takeIf { it.isNotEmpty() }?.let { books.book(it, ::Heard) }
        when {
            sheet.isListening() -> sheet.rows.filterNot { it.isSample() }.forEach { book(it)?.listened(it) }
            sheet.isLibrary() -> sheet.rows.forEach { book(it)?.owned(it) }
        }
    }

    private fun Sheet.isListening() = has("ASIN", "Event Duration Milliseconds")

    private fun Sheet.isLibrary() = has("ASIN") && (has("Is Finished") || has("is_finished"))

    private fun Row.isSample() = this["Audio Type"].contains("Sample", ignoreCase = true)
}

/** One book, put together from both tables. */
private class Heard {
    var title: String = ""
    var length = 0L
    private var author = ""
    private var series: String? = null
    private var stars: Double? = null
    private var finished = false
    private var finishedOn: LocalDate? = null
    private var startedOn: LocalDate? = null
    private var millis = 0L
    private var kinds = emptyList<String>()

    /** An audiobook in parts has the same stretch once for each of them. */
    private val stretches = mutableSetOf<String>()

    fun listened(row: Row) {
        if (title.isEmpty()) title = titleAndSeries(row["Product Name"]).first.replace(Part, "")
        val heard = row["Event Duration Milliseconds"].toLongOrNull() ?: 0
        val stretch = listOf("Start Date", "Start Position Milliseconds", "End Position Milliseconds")
            .joinToString(" ") { row[it].take(LongestMoment) }
        if (heard < ShortestStretch || !stretches.add(stretch)) return
        millis += heard
        val day = dayOf(row["Start Date"])
        startedOn = listOfNotNull(startedOn, day).minOrNull()
        length = maxOf(length, row["Book Length Milliseconds"].toLongOrNull() ?: 0)
        val end = row["End Position Milliseconds"].toLongOrNull() ?: 0
        if (length > ShortestBook && end >= length * AsGoodAsTheEnd) {
            finished = true
            finishedOn = listOfNotNull(finishedOn, dayOf(row["End Date"]) ?: day).maxOrNull()
        }
    }

    fun owned(row: Row) {
        val (name, inTitle) = titleAndSeries(row.any("Title", "Product Name"))
        title = name
        author = authorOf(row["Authors"])
        series = Regex("title:([^,;]+)").find(row["Book Series Info"])?.groupValues?.get(1)?.trim() ?: inTitle
        stars = starsOf(row.any("My Rating: Overall", "My Rating", "rating"))
        finished = finished || row.any("Is Finished", "is_finished").lowercase() in setOf("yes", "true", "1")
        val minutes = row.any("Length in Minutes", "length_in_minutes").toLongOrNull() ?: 0
        length = maxOf(length, minutes * MinuteMillis)
        kinds = row.any("Category", "Categories", "genre").split(',', ';', '>').map { it.trim() }
    }

    fun toFound() = FoundPast(
        title = title,
        author = author,
        series = series,
        startedOn = startedOn,
        finishedOn = finishedOn,
        finished = finished,
        opened = finished || millis >= MinuteMillis,
        stars = stars,
        minutes = (millis / MinuteMillis).toInt().takeIf { it > 0 },
        kinds = kinds
    )
}
