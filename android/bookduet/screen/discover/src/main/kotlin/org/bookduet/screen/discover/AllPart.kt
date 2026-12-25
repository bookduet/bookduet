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
import org.bookduet.ui.Chips
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.PlainRow
import org.bookduet.ui.numberText

/** The lists of the best books one can go to. */
private sealed interface BestList {
    data object Bestsellers : BestList
    data class OfGenre(val name: String) : BestList
    data object Authors : BestList
    data object Services : BestList
}

/** C2: what other readers love, whether or not it is here. */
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
    if (board.rows.isEmpty() && board.busy) item(key = "waiting") { RowToCome(lines = 2) }
    first.forEach { row -> item(key = row.id) { CoverRow(row, scored = true, taps) } }
    item(key = "best") { BestRated(genres, taps.go) }
    rest.forEach { row ->
        if (row.kind == Kind.NowAsAudio) {
            nowAsAudio(row, taps, onNarrators)
        } else {
            item(key = row.id) { CoverRow(row, scored = true, taps) }
        }
    }
    if (free.isNotEmpty() && board.rows.isEmpty()) {
        item(key = "free") {
            Column {
                Heading(stringResource(R.string.free_loved))
                Covers(free, taps.onOpen)
            }
        }
    }
    item(key = "server") { ServerNote(board.there, board.failed, board.since, today, taps.go, onAgain) }
}

@Composable
private fun BestRated(genres: List<String>, go: (To) -> Unit) = Column {
    Heading(stringResource(R.string.best_rated))
    Chips(
        listOf(BestList.Bestsellers) + genres.take(MostGenres).map(BestList::OfGenre) + BestList.Authors +
            BestList.Services,
        emptySet(),
        { list ->
            when (list) {
                BestList.Bestsellers -> stringResource(R.string.bestsellers)
                is BestList.OfGenre -> list.name
                BestList.Authors -> stringResource(R.string.by_authors)
                BestList.Services -> stringResource(R.string.by_service)
            }
        },
        { list ->
            go(
                when (list) {
                    BestList.Bestsellers -> To.Bestsellers
                    is BestList.OfGenre -> To.BestOf(list.name)
                    BestList.Authors -> To.BestAuthors
                    BestList.Services -> To.Filter()
                }
            )
        }
    )
}

private fun LazyListScope.nowAsAudio(row: SuggestionRow, taps: RowTaps, onNarrators: (Suggestion) -> Unit) {
    item(key = row.id) { RowHeading(row, taps.go) }
    row.books.forEach { one ->
        item(key = "${row.id} ${one.same}") {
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
