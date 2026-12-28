package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.server.Suggestions.Kind
import org.bookduet.suggestions.CoverRow
import org.bookduet.suggestions.PickOne
import org.bookduet.suggestions.RowHeading
import org.bookduet.suggestions.RowTaps
import org.bookduet.suggestions.Suggestion
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR

/** C1: what to read next among the reader's own books. */
@Composable
internal fun MinePart(
    state: MineState,
    today: LocalDate,
    taps: RowTaps,
    onAgain: () -> Unit,
    onRead: (Suggestion) -> Unit
) {
    val board = state.board
    if (board.rows.isEmpty() && board.busy) return Waiting()
    Rows {
        state.arrived.forEach { text ->
            item(key = "arrived $text") {
                GoRow(
                    stringResource(R.string.now_there, text),
                    { taps.go(To.Search(text)) },
                    text = stringResource(R.string.now_there_text),
                    icon = UiR.drawable.ic_search
                )
            }
        }
        if (board.rows.isNotEmpty() && (board.there || state.genres.isNotEmpty())) {
            item(key = "best") { BestRated(state.genres, isLocked = !board.there, taps.go, yours = true) }
        }
        board.rows.forEach { row ->
            item(key = row.id) {
                if (row.kind == Kind.Pick) Column {
                    RowHeading(row, taps)
                    PickOne(row.books, state.likedBy, taps.onOpen, onRead)
                }
                else CoverRow(row, standing = false, taps)
            }
        }
        if (board.rows.isEmpty()) item { NothingOfTheirs(state.hasBooks, taps.go) }
        // The phone's own rows need no server, so its silence is only news when something of it is shown.
        if (board.there && board.failed && board.since != null) {
            item { ServerNote(board.there, failed = true, board.since, today, taps.go, onAgain) }
        }
    }
}

@Composable
private fun NothingOfTheirs(hasBooks: Boolean, go: (To) -> Unit) = Column {
    Heading(stringResource(R.string.mine_empty))
    Note(stringResource(if (hasBooks) R.string.mine_read_all else R.string.mine_empty_text))
    if (!hasBooks) GoRow(stringResource(R.string.add_source), { go(To.AddSource) }, icon = UiR.drawable.ic_add)
}
