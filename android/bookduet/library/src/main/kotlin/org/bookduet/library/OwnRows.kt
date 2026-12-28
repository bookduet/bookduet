package org.bookduet.library

import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import org.bookduet.store.Lists
import org.bookduet.store.Nexts
import org.bookduet.store.Other
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText

/** What the reader wants to read: their own books, and those they don't have. */
data class WantedBooks(val list: Long, val yours: List<ShelfBook>, val others: List<Other>)

/** A few of the reader's own books, chosen by what happened to them. */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class OwnRows(
    private val nexts: Nexts,
    private val shelf: Shelf,
    private val past: PastBooks,
    private val lists: Lists,
    private val own: OwnLists
) {
    /** Those the reader is in, the one opened last first. */
    fun openNow(limit: Int): Flow<List<ShelfBook>> = nexts.openNow(limit).fromShelf()

    /** Those that came last, without a library that came as a whole. The first few books are news all the same. */
    fun justAdded(limit: Int): Flow<List<ShelfBook>> = shelf.count(Shown()).distinctUntilChanged()
        .mapLatest { nexts.newlyAdded(if (it > limit) Settling else Ever, limit) }.fromShelf()

    /** Those on the phone, the one opened last first. */
    fun saved(limit: Int): Flow<List<ShelfBook>> =
        shelf.count(Saved).mapLatest { shelf.ids(Saved).take(limit) }.fromShelf()

    /** The best unread ones of the authors the reader read most, a few of each. */
    fun byAuthorsRead(limit: Int): Flow<List<ShelfBook>> =
        combine(past.authorsRead(MostAuthors).distinctUntilChanged(), shelf.count(Shown()).distinctUntilChanged()) {
                authors, _ -> authors
        }.mapLatest { authors ->
            val each = authors.map { nexts.unreadOf(plainText(it), OfOneAuthor) }
            List(OfOneAuthor) { place -> each.mapNotNull { it.getOrNull(place) } }.flatten().distinct().take(limit)
        }.fromShelf()

    val wanted: Flow<WantedBooks> = flow {
        val list = own.wanted()
        emitAll(
            combine(lists.on(list).mapLatest { all -> onShelf(all.mapNotNull { it.work }) }, lists.othersOn(list)) {
                    yours, others -> WantedBooks(list, yours.filter { !it.finished }, others)
            }
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private fun Flow<List<Long>>.fromShelf(): Flow<List<ShelfBook>> =
        distinctUntilChanged().mapLatest(::onShelf).distinctUntilChanged().flowOn(Dispatchers.Default)

    private suspend fun onShelf(works: List<Long>): List<ShelfBook> {
        val found = works.chunked(AtOnce).flatMap { nexts.works(it) }.associateBy { it.work.id }
        return works.mapNotNull { found[it]?.toShelfBook() }
    }

    private companion object {
        val Saved = Shown(saved = true)
        const val MostAuthors = 12
        const val OfOneAuthor = 3
        const val AtOnce = 500

        /** How long a source that was just connected is still bringing what it had. */
        val Settling = 1.days.inWholeMilliseconds
        const val Ever = Long.MIN_VALUE / 2
    }
}
