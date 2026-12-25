package org.bookduet.screen.reader.book

import kotlin.math.ceil
import kotlin.math.roundToInt

/** An entry of the contents. [at] is where it starts, from 0 to 1, once the page has looked. */
data class Chapter(val id: Int, val title: String, val href: String, val depth: Int, val at: Double? = null)

/** What is on the page: from [start] to [end], both from 0 to 1. [cfi] is the exact place of its first word. */
data class Spot(
    val cfi: String,
    val start: Double,
    val end: Double,
    /** The [Chapter.id]. */
    val chapter: Int? = null,
    val atEnd: Boolean = false,
    /** The reader has turned to it. They haven't when the app went there, or when only the layout changed. */
    val turned: Boolean = false,
    /** The bookmarks on this page. */
    val bookmarks: List<String> = emptyList()
)

/** How long a book is. The page counts characters; printed pages are the edition's, or as many as that would fill. */
data class Length(val characters: Int, val printed: Int? = null) {
    val pages: Int = printed ?: ceil(characters / CharactersOnPage).toInt().coerceAtLeast(1)

    /** The page [fraction] is on, from 1. */
    fun page(fraction: Double): Int = ((fraction + Rounding) * pages).toInt().coerceIn(0, pages - 1) + 1

    /** Null when the book has no text, such as a comic. */
    fun minutes(from: Double, to: Double, speed: Double): Int? = if (characters == 0) {
        null
    } else {
        ((to - from).coerceAtLeast(0.0) * characters / speed).roundToInt()
    }

    private companion object {
        /** A page of a printed book, spaces and all. */
        const val CharactersOnPage = 1800.0

        /** A place at the top of a page isn't on the one before for want of a digit. */
        const val Rounding = 1e-7
    }
}

/** The number of the chapter that [spot] is in, in the list. The page's own answer comes first. */
fun List<Chapter>.current(spot: Spot): Int? = indexOfFirst { it.id == spot.chapter }.takeIf { it >= 0 }
    ?: indexOfLast { it.at != null && it.at <= spot.start }.takeIf { it >= 0 }

/** The chapter that a place in the book is in. */
fun List<Chapter>.at(fraction: Double): Chapter? = lastOrNull { it.at != null && it.at <= fraction + Near }

/** Where the chapter at [index] ends: where the next one starts. Null while that isn't known. */
fun List<Chapter>.endOf(index: Int): Double? {
    val start = get(index).at ?: return null
    val after = drop(index + 1)
    return if (after.any { it.at == null }) null else after.firstOrNull { it.at!! > start }?.at ?: 1.0
}

private const val Near = 1e-7

/** How fast the reader reads, in characters a minute, after a page of [characters] took [millis]. */
fun learnt(speed: Double, characters: Double, millis: Long): Double {
    val now = characters / (millis / MillisInMinute)
    // A page passed over, or one left open, says nothing about reading.
    return if (now in Slowest..Fastest) speed + (now - speed) * Weight else speed
}

private const val MillisInMinute = 60_000.0
private const val Slowest = 200.0
private const val Fastest = 4000.0
private const val Weight = 0.05
