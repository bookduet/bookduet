package org.bookduet.library.history

import org.bookduet.store.Past
import org.bookduet.store.plainTitle

/** A file with a reading history, compared with what an older one brought. */
internal class NewerFile(found: List<Pair<FoundPast, Past>>) {

    /** By [Past.same]: one that is there twice is one book. */
    val books: Map<String, Past> =
        found.map { (_, past) -> past }.groupingBy { it.same }.reduce { _, one, other -> one.with(other) }

    val sittings: List<Pair<String, List<FoundSitting>>> =
        found.filter { (book, _) -> book.sittings.isNotEmpty() }.map { (book, past) -> past.same to book.sittings }

    /** What an older version called each book, by the whole title and maybe without the author. */
    private val renamed: Map<String, String> =
        found.associate { (_, past) -> sameOf(past.title, "") to past.same } +
            found.associate { (book, past) -> sameOf(book.title, "") to past.same } +
            found.associate { (book, past) -> sameOf(book.title, book.author) to past.same } +
            books.keys.associateWith { it }

    private val hasDates = books.values.any { it.finishedAt != null }
    private val hasStars = books.values.any { it.stars != null }

    /** The [Past.same] that [old] has in this file. An older version kept more of a title, or read it another way. */
    fun nameOf(old: Past): String = renamed[old.same] ?: sameOf(plainTitle(old.title, old.series), old.author)

    /** A newer file has most of the older one's books. */
    fun isSameHistory(old: List<Past>) =
        old.isNotEmpty() && old.count { nameOf(it) in books } * 2 >= minOf(old.size, books.size)

    /**
     * With nine tenths of the [old] books it is the whole history, unless it is of a kind that knows less. [timed] has
     * the book of each old sitting.
     */
    fun isWhole(old: Map<String, Past>, timed: List<String>): Boolean {
        val hasBooks = old.keys.count { it in books } * Whole >= old.size * AlmostWhole
        val hasTime = sittings.size * 2 >= timed.distinct().size
        val hasRest = listOf(Past::finishedAt, Past::startedAt, Past::minutes).all { known ->
            books.values.count { known(it) != null } * 2 >= old.values.count { known(it) != null }
        }
        return hasDates && hasBooks && hasTime && hasRest
    }

    /** [Past.counts] follows what is known of the book now, unless the reader had decided. */
    fun updated(old: Past, isWhole: Boolean): Past {
        val new = books.getValue(nameOf(old))
        val now = old.with(new).let { if (isWhole) it.onlyAs(new) else it }
        return if (old.counts == old.countsAtFirst()) now.copy(counts = now.countsAtFirst()) else now
    }

    private fun Past.onlyAs(new: Past) = copy(
        startedAt = new.startedAt,
        finishedAt = new.finishedAt,
        finished = new.finished,
        opened = new.opened,
        stars = if (hasStars) new.stars else stars,
        minutes = new.minutes
    )

    private companion object {
        const val AlmostWhole = 9
        const val Whole = 10
    }
}

internal fun sameOf(title: String, author: String) =
    Past(import = 0, title = title.trim().take(Limits.Letters), author = author.trim().take(Limits.Letters)).same

/** Both know the same book: a second edition in the file, or the same history a year later. */
private fun Past.with(new: Past) = copy(
    title = new.title,
    author = new.author.ifEmpty { author },
    same = new.same,
    isbn = isbn ?: new.isbn,
    series = new.series ?: series,
    genres = new.genres ?: genres,
    startedAt = listOfNotNull(startedAt, new.startedAt).minOrNull(),
    finishedAt = listOfNotNull(finishedAt, new.finishedAt).maxOrNull(),
    finished = finished || new.finished,
    opened = opened || new.opened,
    stars = new.stars ?: stars,
    minutes = listOfNotNull(minutes, new.minutes).maxOrNull(),
    forChildren = forChildren || new.forChildren
)
