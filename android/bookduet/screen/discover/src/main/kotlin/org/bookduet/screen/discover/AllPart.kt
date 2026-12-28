package org.bookduet.screen.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.server.Suggestions.Kind
import org.bookduet.suggestions.Board
import org.bookduet.suggestions.CoverRow
import org.bookduet.suggestions.Covers
import org.bookduet.suggestions.Rating
import org.bookduet.suggestions.RowHeading
import org.bookduet.suggestions.RowTaps
import org.bookduet.suggestions.RowToCome
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow
import org.bookduet.ui.Chips
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.LockedChips
import org.bookduet.ui.PlainRow
import org.bookduet.ui.numberText

/** The lists of the best books one can go to. */
private sealed interface BestList {
    data object Bestsellers : BestList
    data class OfGenre(val name: String) : BestList
    data object Authors : BestList
    data object Services : BestList
}

/** C2, or C14 without a server: what other readers love, whether or not it is here. */
@Composable
internal fun AllPart(
    board: Board,
    genres: List<String>,
    free: List<Suggestion>,
    today: LocalDate,
    taps: RowTaps,
    onNarrators: (Suggestion) -> Unit,
    onAgain: () -> Unit
) = Rows {
    val (first, rest) = board.rows.filter { it.kind != Kind.NewByAuthors }.partition { it.kind == Kind.LovedInGenres }
    val server = @Composable { ServerNote(board.there, board.failed, board.since, today, taps.go, onAgain) }
    if (!board.there) item(key = "server") { server() }
    if (board.rows.isEmpty() && board.busy) item(key = "waiting") { RowToCome(lines = 2) }
    first.forEach { row -> item(key = row.id) { CoverRow(row, standing = true, taps) } }
    item(key = "best") { BestRated(genres, isLocked = !board.there, taps.go) }
    rest.forEach { row ->
        if (row.kind == Kind.NowAsAudio) {
            nowAsAudio(row, taps, onNarrators)
        } else {
            item(key = row.id) { CoverRow(row, standing = true, taps) }
        }
    }
    if (free.isNotEmpty() && board.rows.isEmpty()) {
        item(key = "free") {
            Column {
                Heading(stringResource(R.string.free_loved))
                Covers(free, taps.onOpen) { Rating(it) }
            }
        }
    }
    if (board.there) item(key = "server") { server() }
}

/**
 * Only a server knows them. Without one they are grey, and lead to what it is good for, but the phone can sort the
 * reader's own books by itself.
 */
@Composable
internal fun BestRated(genres: List<String>, isLocked: Boolean, go: (To) -> Unit, yours: Boolean = false) = Column {
    val ofGenres = genres.take(MostGenres).map(BestList::OfGenre)
    val lists = listOf(BestList.Bestsellers) + ofGenres + BestList.Authors + BestList.Services
    // Among the reader's own they stand on top, where nothing else could be meant.
    if (!yours) Heading(stringResource(R.string.best_rated))
    if (isLocked && yours) {
        Chips(ofGenres, emptySet(), { it.name }, { go(it.place(yours = true)) })
    } else if (isLocked) {
        LockedChips(lists.map { it.name() }, stringResource(R.string.only_with_server), { go(To.WhatServerAdds) })
    } else {
        Chips(lists, emptySet(), { it.name() }, { go(it.place(yours)) })
    }
}

@Composable
private fun BestList.name() = when (this) {
    BestList.Bestsellers -> stringResource(R.string.bestsellers)
    is BestList.OfGenre -> name
    BestList.Authors -> stringResource(R.string.by_authors)
    BestList.Services -> stringResource(R.string.by_service)
}

/** Among the reader's own books when they are [yours]. What sells most is asked of the shops, whoever has it. */
private fun BestList.place(yours: Boolean) = when (this) {
    BestList.Bestsellers -> To.Bestsellers
    is BestList.OfGenre -> To.BestOf(name, yours = yours)
    BestList.Authors -> To.BestAuthors
    BestList.Services -> To.Filter()
}

private fun LazyListScope.nowAsAudio(row: SuggestionRow, taps: RowTaps, onNarrators: (Suggestion) -> Unit) {
    item(key = row.id) { RowHeading(row, taps) }
    row.books.forEach { one ->
        item(key = "${row.id} ${one.key}") {
            val places = one.book.shops.size
            PlainRow(
                one.book.title,
                Modifier.clickable(role = Role.Button) { onNarrators(one) },
                pluralStringResource(R.plurals.from_places, places, numberText(places)).takeIf { places > 0 },
                start = { Cover(one.book.title, one.cover, width = 44.dp) }
            ) { LinkText(stringResource(R.string.see), { onNarrators(one) }) }
        }
    }
}

private const val MostGenres = 4
