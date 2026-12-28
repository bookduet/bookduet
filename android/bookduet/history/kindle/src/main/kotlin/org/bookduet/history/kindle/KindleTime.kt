package org.bookduet.history.kindle

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneOffset
import org.bookduet.library.history.FoundSitting
import org.bookduet.library.history.HistoryProblem
import org.bookduet.library.history.dayOf

/**
 * When something was read or heard. Two tables have the same reading: that of the devices goes further back, and the
 * one behind Kindle's own statistics has some that no device wrote down. A third has what was narrated.
 */
internal class KindleTime {
    private data class Stretch(
        val asin: String,
        val from: Long,
        val to: Long,
        val millis: Long,
        val heard: Boolean = false
    )

    private val onDevices = mutableListOf<Stretch>()
    private val inInsights = mutableListOf<Stretch>()

    /** Those without a length say which book the next ones are from. */
    private val narrated = mutableListOf<Stretch>()

    fun isEmpty() = onDevices.isEmpty() && inInsights.isEmpty()

    /** A book left open on a computer is no reading: a page that wasn't turned counts for so long at most. */
    fun onDevice(asin: String, from: String, to: String, millis: String, pages: String) {
        val most = pages.toDoubleOrNull()?.let { (it.toLong() + 1).coerceIn(1, Most.toLong()) * LongestPage }
        onDevices.add(asin, from, to, millis, most ?: Long.MAX_VALUE)
    }

    fun inInsights(asin: String, from: String, to: String, millis: String) = inInsights.add(asin, from, to, millis)

    private fun MutableList<Stretch>.add(
        asin: String,
        from: String,
        to: String,
        millis: String,
        most: Long = Long.MAX_VALUE
    ) {
        val long = millis.toDoubleOrNull()?.toLong()?.takeIf { it in 1..Longest } ?: return
        val end = momentOf(to)
        val start = momentOf(from) ?: end?.minus(long) ?: return
        val until = (end ?: 0).coerceIn(start + long, start + Longest)
        // Where in it the pages were turned isn't known. The rest is free for what was read elsewhere meanwhile.
        if (asin.isNotEmpty()) keep(Stretch(asin, start, if (long > most) start + most else until, minOf(long, most)))
    }

    /** Written down when the voice stopped. Most rows don't name the book: it is the one of the row before. */
    fun narrated(asin: String, at: String, seconds: String) {
        val end = momentOf(at) ?: return
        val long = ((seconds.toDoubleOrNull() ?: 0.0) * SecondMillis).toLong().coerceIn(0, HalfADay)
        if (asin.isNotEmpty() || long > 0) narrated.keep(Stretch(asin, end - long, end, long, heard = true))
    }

    private fun MutableList<Stretch>.keep(stretch: Stretch) {
        if (size >= Most) throw HistoryProblem.TooLarge()
        add(stretch)
    }

    /** By the ASIN of the book, in the order they were. */
    fun sittings(): Map<String, List<FoundSitting>> {
        // A table can be in the file twice.
        val onDevices = onDevices.distinct()
        val devices = Taken(onDevices)
        val read = onDevices + inInsights.distinct().filter { devices.within(it.from, it.to) == 0L }
        val eyes = Taken(read)
        val heard = named(narrated.distinct().sortedBy { it.to }).mapNotNull { stretch ->
            // Who reads along with the voice reads.
            val alone = stretch.millis - eyes.within(stretch.from, stretch.to)
            stretch.takeIf { alone >= MinuteMillis }?.run { Stretch(asin, from, to, alone, heard = true) }
        }
        return (read + heard).groupBy { it.asin }.mapValues { (_, all) ->
            all.groupBy { it.heard }.values.flatMap { joined(it.sortedBy(Stretch::from)) }.sortedBy { it.startedAt }
        }
    }

    private fun named(narrated: List<Stretch>): List<Stretch> {
        var last: Stretch? = null
        return narrated.mapNotNull { stretch ->
            if (stretch.asin.isNotEmpty()) last = stretch
            val book = last?.takeIf { stretch.from - it.to < HalfADay } ?: return@mapNotNull null
            stretch.run { Stretch(book.asin, from, to, millis, heard) }.takeIf { it.millis > 0 }
        }
    }

    /** A device writes a new row whenever it wakes up. */
    private fun joined(stretches: List<Stretch>): List<FoundSitting> {
        val all = mutableListOf<FoundSitting>()
        stretches.forEach { next ->
            val last = all.lastOrNull()
            val end = maxOf(last?.endedAt ?: 0, next.to)
            if (last != null && next.from - last.endedAt < ShortBreak && end - last.startedAt <= Longest) {
                val millis = minOf(last.millis + next.millis, end - last.startedAt)
                all[all.lastIndex] = last.copy(endedAt = end, millis = millis)
            } else {
                all += FoundSitting(next.from, next.to, next.millis, next.heard)
            }
        }
        return all
    }

    /** The moments that are in [stretches], and how many of them are in others. */
    private class Taken(stretches: List<Stretch>) {
        private val from = mutableListOf<Long>()
        private val to = mutableListOf<Long>()

        init {
            stretches.sortedBy { it.from }.forEach {
                if (to.isNotEmpty() && it.from <= to.last()) {
                    to[to.lastIndex] = maxOf(to.last(), it.to)
                } else {
                    from += it.from
                    to += it.to
                }
            }
        }

        fun within(start: Long, end: Long): Long {
            val first = to.binarySearch(start).let { if (it < 0) -it - 1 else it }
            return (first..from.lastIndex).asSequence().takeWhile { from[it] < end }
                .sumOf { minOf(to[it], end) - maxOf(from[it], start) }
        }
    }

    private companion object {
        const val SecondMillis = 1000
        const val MinuteMillis = 60_000L
        const val LongestPage = 15 * MinuteMillis
        const val ShortBreak = 10 * MinuteMillis
        const val HalfADay = 12 * 60 * MinuteMillis
        const val Longest = 2 * HalfADay

        /** Thirteen years of reading have 60,000. */
        const val Most = 1_000_000

        /** Kindle is from 2007. */
        val Possible = Instant.parse("2007-01-01T00:00:00Z")..Instant.parse("2100-01-01T00:00:00Z")

        /** A table with only days counts for its days all the same. */
        fun momentOf(text: String): Long? = try {
            Instant.parse(text)
        } catch (_: DateTimeException) {
            dayOf(text)?.atTime(Noon, 0)?.toInstant(ZoneOffset.UTC)
        }?.takeIf { it in Possible }?.toEpochMilli()

        const val Noon = 12
    }
}
