package org.bookduet.history.kindle

import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.Row
import org.bookduet.library.history.authorOf
import org.bookduet.library.history.titleAndSeries

/** One book, put together from many tables, in whatever order these come. */
internal class KindleBook {
    var bought = false
        private set
    private var title: String = ""
    private var author = ""
    private var series: String? = null
    private val kinds = mutableSetOf<String>()
    private val millis = LongArray(2)
    private var startedOn: LocalDate? = null
    private var finishedOn: LocalDate? = null
    private var finished = false

    val isRead: Boolean get() = finished || minutes > 0

    /** Both tables have the same reading; the older one goes further back, the newer one has more devices. */
    private val minutes: Int get() = (millis.max() / MinuteMillis).toInt()

    fun named(name: String) = apply {
        if (title.isEmpty() && name.isNotEmpty()) {
            val (its, inSeries) = titleAndSeries(name)
            title = its
            series = series ?: inSeries
        }
    }

    fun by(name: String, lastFirst: Boolean) = apply {
        if (author.isEmpty()) author = authorOf(name, lastFirst)
    }

    fun about(row: Row) {
        by(row["Author Name"], lastFirst = false)
        by(row["Sortable Author Name"], lastFirst = true)
        if (series == null) series = row["Series Title"].ifEmpty { null }
        row["Genre"].takeIf { it.isNotEmpty() }?.takeIf { kinds.size < MostKinds }?.let {
            kinds += it.take(
                LongestKind
            )
        }
        if (row["Ownership Type"].contains("Purchase", ignoreCase = true)) bought = true
    }

    fun read(time: String, day: LocalDate?, table: Int) {
        val long = time.toDoubleOrNull()?.toLong() ?: return
        if (long <= 0) return
        millis[table] += long
        startedOn = listOfNotNull(startedOn, day).minOrNull()
    }

    fun finished(day: LocalDate?) {
        finished = true
        finishedOn = listOfNotNull(finishedOn, day).maxOrNull()
    }

    fun owned(purchase: Boolean) {
        bought = bought || purchase
    }

    fun toFound() = FoundPast(
        title = title,
        author = author,
        series = series,
        startedOn = startedOn.takeIf { isRead },
        finishedOn = finishedOn,
        finished = finished,
        opened = isRead,
        minutes = minutes.takeIf { it > 0 },
        kinds = kinds.toList()
    )

    companion object {
        const val Devices = 0
        const val Insights = 1
        private const val MostKinds = 10
        private const val LongestKind = 100
        private const val MinuteMillis = 60_000L
    }
}
