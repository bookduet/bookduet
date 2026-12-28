package org.bookduet.screen.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.server.Suggestions.Kind
import org.bookduet.ui.Card
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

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
                if (row.kind == Kind.Pick) Pick(row, state.likedBy, taps, onRead)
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

/** One book for who doesn't want to choose, and another when it isn't the right one. */
@Composable
private fun Pick(row: SuggestionRow, likedBy: Map<String, Int>, taps: RowTaps, onRead: (Suggestion) -> Unit) {
    var turn by rememberSaveable { mutableIntStateOf(0) }
    val one = row.books[turn % row.books.size]
    Column {
        RowHeading(row, taps)
        Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
            Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.clickable(role = Role.Button) { taps.onOpen(one) },
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically
                ) {
                    Cover(one.book.title, one.cover, width = 72.dp)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Text(one.book.title, style = MaterialTheme.typography.titleMedium)
                        Rating(one)
                        SoftText(reasonFor(one, likedBy) ?: stringResource(R.string.why_unread))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val hears = one.yours?.hasText == false
                    MainButton(
                        stringResource(if (hears) R.string.listen else R.string.read),
                        { onRead(one) },
                        Modifier.weight(1f)
                    )
                    if (row.books.size > 1) {
                        SoftButton(stringResource(R.string.another), { turn++ }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
