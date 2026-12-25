package org.bookduet.player

import kotlin.math.abs
import kotlin.math.roundToLong
import org.bookduet.store.plainText

/** Where a sound is: in the [piece]th file or sentence of a book, [millis] from its start. */
internal data class Spot(val piece: Int, val millis: Long)

/**
 * The pieces of a book, one after the other, as one line of time with chapters on it. A piece is a file of an
 * audiobook, a chapter a server made or a sentence the phone says. A length may be a guess: see [at].
 */
internal class Line(private val lengths: List<Long>, chapters: List<Chapter>) {

    /** [at] is where it starts, since the start of the book. */
    data class Chapter(val title: String?, val at: Long)

    private val starts = lengths.runningFold(0L, Long::plus)
    val total: Long = starts.last()
    val pieces: Int get() = lengths.size

    /** There is always one, starting where the book does. */
    val chapters: List<Chapter> = chapters.filter { it.at in 0..total }.sortedBy { it.at }.distinctBy { it.at }.let {
        if (it.isEmpty() || it.first().at > 0) listOf(Chapter(null, 0)) + it else it
    }

    fun startOf(piece: Int): Long = starts[piece]

    fun lengthOf(piece: Int): Long = lengths[piece]

    /**
     * Since the start of the book, for a spot in a piece that turned out to last [really]. A sentence never lasts just
     * as long as was guessed: what counts is how far it is.
     */
    fun at(spot: Spot, really: Long? = null): Long {
        val length = lengths[spot.piece]
        val inside = if (really == null || really <= 0) spot.millis else spot.millis * length / really
        return starts[spot.piece] + inside.coerceIn(0, length)
    }

    /** The end of the book is the end of its last piece. */
    fun spotAt(millis: Long): Spot {
        val at = millis.coerceIn(0, total)
        val next = starts.subList(0, pieces).binarySearch { if (it <= at) -1 else 1 }
        val piece = (-next - 2).coerceAtLeast(0)
        return Spot(piece, at - starts[piece])
    }

    fun chapterAt(millis: Long): Int = chapters.indexOfLast { it.at <= millis }.coerceAtLeast(0)

    fun endOf(chapter: Int): Long = chapters.getOrNull(chapter + 1)?.at ?: total

    fun fractionAt(millis: Long): Double = if (total <= 0) 0.0 else (millis.toDouble() / total).coerceIn(0.0, 1.0)

    /**
     * The text and a voice that reads it don't run side by side, but their [chapter]s have the same names: a place in
     * one of them stays in it.
     */
    fun atFraction(fraction: Double, chapter: String? = null): Long {
        val at = (fraction.coerceIn(0.0, 1.0) * total).roundToLong()
        val name = chapter?.let(::plainText)?.ifEmpty { null } ?: return at
        val index = chapters.indices.singleOrNull { plainText(chapters[it].title.orEmpty()) == name } ?: return at
        val start = chapters[index].at
        // That far off, the two only number their chapters differently.
        return at.coerceIn(start, maxOf(start, endOf(index) - 1)).takeIf { abs(it - at) < total * Apart } ?: at
    }

    private companion object {
        const val Apart = 0.15
    }
}
