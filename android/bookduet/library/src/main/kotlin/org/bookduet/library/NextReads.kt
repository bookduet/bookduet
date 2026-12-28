package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import org.bookduet.store.Nexts
import org.bookduet.store.Taste
import org.bookduet.store.Tastes
import org.bookduet.store.Work

/** The next part of a series, after the [last] one the reader finished. */
data class NextPart(val book: ShelfBook, val last: Work)

/** Unread books close to [to], the closest first. */
data class CloseBooks(val to: Work, val books: List<CloseBook>)

data class CloseBook(val book: ShelfBook, val common: Common)

/** What to read after a book. */
sealed interface ReadNext {
    val book: ShelfBook

    data class Part(override val book: ShelfBook) : ReadNext
    data class Close(override val book: ShelfBook, val common: Common) : ReadNext
}

/**
 * Which of the reader's own books to read next. It asks only the phone's database, so it works without a server.
 *
 * How close two books are is [Closeness]'s rule. The database finds the few hundred candidates, so that the rule is
 * worked out for those and not for a whole library.
 */
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // One for each thing a screen may ask for.
class NextReads(private val nexts: Nexts, private val tastes: Tastes) {

    /** One part for each series the reader is in, the series they read last first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun nextParts(limit: Int): Flow<List<NextPart>> =
        combine(nexts.lastFinishedInSeries(LookBack), nexts.newest().distinctUntilChanged()) { finished, _ -> finished }
            .mapLatest { finished ->
                finished.groupBy { it.series to it.author }.values.asSequence()
                    .map { parts -> parts.maxBy { it.seriesNumber ?: 0.0 } }.toList()
                    .mapNotNull { last -> partAfter(last)?.let { NextPart(it, last) } }
                    .filter { !it.book.started }.take(limit)
            }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * Books close to the last one the reader read that has [Enough] of them, or else to the one with the most: a row
     * of one book is no row. It is looked for again whenever [again] says so, and says so each time: a library that is
     * being fetched changes faster than one can look, so what has begun is finished first.
     */
    fun closeToLast(limit: Int, again: Flow<*>): Flow<CloseBooks?> =
        combine(nexts.lastRead(Anchors).distinctUntilChanged(), again, tastes.all()) { read, _, _ -> read }
            .conflate().map { read ->
                var most: CloseBooks? = null
                for (book in read) {
                    val close = CloseBooks(book, closeTo(book, limit))
                    if (close.books.size > (most?.books?.size ?: 0)) most = close
                    if (close.books.size >= Enough) break
                }
                most
            }.flowOn(Dispatchers.Default)

    /** The unread books closest to [to]. */
    suspend fun closeTo(to: Work, limit: Int): List<CloseBook> {
        val worth = worthOf(to.genreList())
        val candidates = nexts.nearest(worth.filterValues { it > 0 }, Candidates) +
            nexts.unreadOf(to.sortAuthor, Candidates)
        val rule = Closeness(to, worth, liking())
        val ranked = nexts.works(candidates.distinct() - to.id)
            .mapNotNull { found -> rule.of(found.work)?.let { (points, common) -> Triple(points, found, common) } }
            .sortedByDescending { it.first }
        val ofAuthor = mutableMapOf<String, Int>()
        val chosen = mutableListOf<CloseBook>()
        for ((_, found, common) in ranked) {
            if (chosen.size == limit) break
            val had = ofAuthor[found.work.sortAuthor] ?: 0
            if (had < OfOneAuthor && isNextInSeries(found.work)) {
                ofAuthor[found.work.sortAuthor] = had + 1
                chosen += CloseBook(found.toShelfBook(), common)
            }
        }
        return chosen
    }

    /** The next part of the series [after] is in, or else the closest book. */
    suspend fun after(after: Work): ReadNext? = partAfter(after)?.let(ReadNext::Part)
        ?: closeTo(after, 1).firstOrNull()?.let { ReadNext.Close(it.book, it.common) }

    /** Which of the books named by title and author the reader has, by its place in [books]. */
    suspend fun yours(books: List<Pair<String, String>>): Map<Int, Long> = nexts.yours(books)

    /** The same of books that each go by several names. */
    suspend fun yoursOfAny(books: List<List<Pair<String, String>>>): Map<Int, Long> = nexts.yoursOfAny(books)

    /** The same, with what the shelf knows of each. */
    suspend fun yoursOnShelf(books: List<List<Pair<String, String>>>): Map<Int, ShelfBook> {
        val found = yoursOfAny(books)
        val shelf = onShelf(found.values.distinct()).associateBy { it.work.id }
        return found.mapNotNull { (index, work) -> shelf[work]?.let { index to it } }.toMap()
    }

    /** The best of the unread books. */
    suspend fun bestUnread(limit: Int): List<ShelfBook> = onShelf(nexts.bestUnread(limit))

    /** The same, as they come and go. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun bestUnreadNow(limit: Int): Flow<List<ShelfBook>> =
        nexts.bestUnreadNow(limit).distinctUntilChanged().mapLatest(::onShelf)

    /** The best unread ones for one evening. */
    suspend fun short(limit: Int): List<ShelfBook> = onShelf(nexts.shortUnread(ShortPages, ShortMinutes, limit))

    private suspend fun onShelf(works: List<Long>): List<ShelfBook> {
        val found = works.chunked(AtOnce).flatMap { nexts.works(it) }.associateBy { it.work.id }
        return works.mapNotNull { found[it]?.toShelfBook() }
    }

    /** Null when the reader doesn't have the very next one, or refused it: part 5 is no use without part 4. */
    private suspend fun partAfter(last: Work): ShelfBook? {
        val number = last.seriesNumber ?: return null
        return nexts.nextPart(last.series ?: return null, last.author, number)
            ?.takeIf { (it.work.seriesNumber ?: 0.0) <= number + 1 && it.reading?.notMyTaste != true }
            ?.toShelfBook()
    }

    /** A later part waits until the ones before it are read. */
    private suspend fun isNextInSeries(book: Work): Boolean {
        val series = book.series ?: return true
        val number = book.seriesNumber ?: return true
        val first = nexts.nextPart(series, book.author, after = -1.0)?.work ?: return true
        return number <= (first.seriesNumber ?: number)
    }

    private suspend fun worthOf(genres: List<String>): Map<String, Double> {
        val some = genres.distinct().take(MostGenres)
        if (some.isEmpty()) return emptyMap()
        val counts = nexts.countGenres(some)
        return some.withIndex().associate { (index, genre) ->
            genre to Closeness.worthOfGenre(counts[index], counts.last())
        }
    }

    private suspend fun liking(): Liking {
        val (liked, never) = tastes.all().first().partition(Taste::liked)
        return Liking(
            liked.map { it.name.lowercase() }.toSet(),
            never.map { it.name.lowercase() }.toSet(),
            nexts.starsOfAuthors().associate { it.sortAuthor to it.stars },
            nexts.languagesRead().toSet()
        )
    }

    private companion object {
        /** How many finished parts of series are looked at, and how many read books. */
        const val LookBack = 100
        const val Anchors = 5
        const val Enough = 3
        const val Candidates = 200
        const val OfOneAuthor = 3
        const val ShortPages = 200
        const val ShortMinutes = 5 * 60
        const val AtOnce = 500

        /** Some sources give a book thirty; the first ones say the most. */
        const val MostGenres = 8
    }
}
