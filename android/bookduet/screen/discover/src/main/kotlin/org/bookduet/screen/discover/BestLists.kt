package org.bookduet.screen.discover

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.filter
import androidx.paging.map
import dev.zacsweers.metro.Inject
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import org.bookduet.library.Order
import org.bookduet.library.Shelf
import org.bookduet.library.Shown
import org.bookduet.server.Advice
import org.bookduet.server.BestAsked
import org.bookduet.server.BookList
import org.bookduet.sources.Genre
import org.bookduet.sources.broadGenre
import org.bookduet.store.Proven
import org.bookduet.suggestions.BooksAtHand
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.Known
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.toSuggestion

/** A list of the best books that the reader asks for. */
data class BestAsk(val genre: String?, val order: BestAsked.Order, val filter: BestFilter)

/** Nobody could answer; the list is as far as it came. */
class NoAnswer : IOException()

/**
 * The best books, a page at a time, from who knows them: our server, the reader's own shelf when they want only their
 * own books or have no server, or the free libraries.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class BestLists(
    private val advice: Advice,
    private val shelf: Shelf,
    private val free: FreeShelf,
    private val hand: BooksAtHand
) {
    /** Whether a list like [ask] is of the reader's own books only, for want of a server. */
    fun isOnlyYours(ask: BestAsk): Flow<Boolean> = advice.there.map { !it && !ask.filter.yours && !ask.filter.free }

    /** Whether one book of a list like [ask] is known to be better than another: only our server has the scores. */
    fun isRanked(ask: BestAsk): Flow<Boolean> = advice.there.map { it || !ask.filter.free }

    /** All there are: see [wanted]. */
    fun books(ask: BestAsk): Flow<PagingData<Suggestion>> = advice.there.flatMapLatest { there ->
        when {
            ask.filter.free -> pages { FreePages(ask) }
            ask.filter.yours || !there -> shelf.books(ask.onShelf()).map { page -> page.map { it.toSuggestion() } }
            else -> pages { ServerPages(ask) }
        }
    }

    /**
     * Those of [books] that the reader wants to see now. What they say of a book looks at the same pages again, so
     * these must be cached.
     */
    fun wanted(books: Flow<PagingData<Suggestion>>, filter: Flow<BestFilter>): Flow<PagingData<Suggestion>> =
        combine(books, filter, hand.known) { page, now, known -> page.filter { now.keeps(it, known) } }

    /** How many there are. Null when nobody can say. */
    fun count(ask: BestAsk): Flow<Int?> = advice.there.flatMapLatest { there ->
        when {
            ask.filter.free -> flowOf(null)
            ask.filter.yours || !there -> shelf.count(ask.onShelf())
            else -> combine(advice.best(ask.atServer(0)), hand.known) { list, known ->
                list.what.left(ask.filter, known)
            }
        }
    }.distinctUntilChanged()

    /** Our server doesn't know what the reader has read or refused. The phone does, but must have the whole list. */
    private suspend fun BookList.left(filter: BestFilter, known: Known): Int? = when {
        books.size >= count -> hand.eachOnce(books).count { filter.keeps(it, known) }
        known.refused.isEmpty() && (known.read.isEmpty() || !filter.unread) -> count
        else -> null
    }

    private fun pages(source: () -> PagingSource<Int, Suggestion>) =
        Pager(PagingConfig(PageSize, enablePlaceholders = false), pagingSourceFactory = source).flow

    private fun BestAsk.atServer(skip: Int) =
        BestAsked(genre, order, filter.from, filter.languages, filter.atLeast, filter.audio, skip)

    private fun BestAsk.onShelf() = Shown(
        if (order == BestAsked.Order.Highest) Order.Highest else Order.Score,
        audio = filter.audio,
        unread = filter.unread,
        genres = setOfNotNull(genre, genre?.let(::broadGenre)),
        languages = filter.languages.toSet(),
        ratings = when (order) {
            BestAsked.Order.Loved -> maxOf(filter.atLeast, 1)..Int.MAX_VALUE
            BestAsked.Order.Highest -> maxOf(filter.atLeast, Proven)..Int.MAX_VALUE
            BestAsked.Order.Gems -> maxOf(filter.atLeast, 1)..<Many
        }
    )

    private inner class ServerPages(private val ask: BestAsk) : Pages() {
        override suspend fun after(had: Int): LoadResult<Int, Suggestion> {
            val list = advice.best(ask.atServer(had)).lastOrNull()?.what ?: return LoadResult.Error(NoAnswer())
            // The list may have changed since the page before.
            val new = hand.suggestions(list.books).new()
            return LoadResult.Page(new, null, (had + list.books.size).takeIf { new.isNotEmpty() && it < list.count })
        }
    }

    /** All at once: which comes first can't be told of a part. */
    private inner class FreePages(private val ask: BestAsk) : Pages() {
        override suspend fun after(had: Int): LoadResult<Int, Suggestion> {
            val genre = ask.genre?.let { Genre.of(it) ?: return LoadResult.Page(emptyList(), null, null) }
            val audio = true.takeIf { ask.filter.audio }
            val found = free.all(ask.filter.languages, audio, genre)
            if (found.books.isEmpty() && found.failed) return LoadResult.Error(NoAnswer())
            return LoadResult.Page(found.books.inOrder(ask.order), null, null)
        }
    }

    /** A page is known by how many books came before it. */
    private abstract class Pages : PagingSource<Int, Suggestion>() {
        private val before = HashSet<String>()

        abstract suspend fun after(had: Int): LoadResult<Int, Suggestion>

        /** Those that weren't on a page before. */
        protected fun List<Suggestion>.new() =
            filter { before.add(it.same) }.filter { it.yours == null || before.add(it.key) }

        override suspend fun load(params: LoadParams<Int>) = after(params.key ?: 0)

        override fun getRefreshKey(state: PagingState<Int, Suggestion>): Int? = null
    }

    private companion object {
        const val PageSize = 100
    }
}
