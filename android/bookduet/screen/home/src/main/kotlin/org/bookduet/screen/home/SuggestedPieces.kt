package org.bookduet.screen.home

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.bookduet.nav.DiscoverPart
import org.bookduet.nav.To
import org.bookduet.server.Suggestions.Kind
import org.bookduet.suggestions.Bestsellers
import org.bookduet.suggestions.Board
import org.bookduet.suggestions.BooksAtHand
import org.bookduet.suggestions.Discoveries
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.ReadersWays
import org.bookduet.suggestions.SuggestionSays

/** The parts of Home that are in Discover too, so that both say the same. */
@Inject
class SuggestedPieces(
    private val discoveries: Discoveries,
    private val bestsellers: Bestsellers,
    private val free: FreeShelf,
    private val hand: BooksAtHand,
    private val says: SuggestionSays,
    private val ways: ReadersWays
) {
    fun pick(): Flow<List<Piece>> = combine(discoveries.mine, flow { emit(says.likedBy()) }) { mine, likedBy ->
        mine.rows.filter { it.kind == Kind.Pick }.map { Piece.Pick(it.books, likedBy) }
    }

    fun becauseOf(): Flow<List<Piece>> = rowsOf(HomePart.BecauseOf, Kind.BecauseOf, yours = true)

    fun loved(): Flow<List<Piece>> = rowsOf(HomePart.Loved, Kind.LovedInGenres, yours = true)

    fun short(): Flow<List<Piece>> = rowsOf(HomePart.Short, Kind.Short, yours = true)

    fun audio(): Flow<List<Piece>> = rowsOf(HomePart.Audio, Kind.NowAsAudio, yours = false)

    /**
     * Of the first shop, what the reader hasn't read, the best loved first and at the end what nobody rated yet. While
     * nobody has answered it says nothing, so that Home goes on showing what there was.
     */
    fun bestsellers(): Flow<List<Piece>> = combine(
        bestsellers.now.filter { it.lists.isNotEmpty() || !it.busy },
        hand.known,
        ways.children
    ) { shops, known, children ->
        val books = shops.lists.firstOrNull()?.lovedFirst()?.let { shop -> shop.books.map { it.value } + shop.unrated }
            .orEmpty()
            .filter { !known.isRead(it) && !known.isRefused(it) && (children || !it.book.children) }
            .distinctBy { it.key }
        listOf(Piece.Row(HomePart.Bestsellers, books.take(InRow), all = To.Bestsellers)).filter { books.isNotEmpty() }
    }

    fun free(): Flow<List<Piece>> = combine(free.find("", emptyList(), audio = false), hand.known) { found, known ->
        val books = found.books.filter { !known.isRead(it) && !known.isRefused(it) }.take(InRow)
        listOf(Piece.Row(HomePart.Free, books, all = To.Discover(DiscoverPart.Free))).filter { books.isNotEmpty() }
    }

    private fun rowsOf(part: HomePart, kind: Kind, yours: Boolean): Flow<List<Piece>> =
        (if (yours) discoveries.mine else discoveries.all).map { board: Board ->
            board.rows.filter { it.kind == kind }.take(MostRows)
                .map { Piece.Row(part, it.books.take(InRow), it, To.BestOf(row = it.id, yours = yours)) }
        }

    private companion object {
        const val MostRows = 3
        const val InRow = 20
    }
}
