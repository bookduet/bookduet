package org.bookduet.screen.discover

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.library.Country
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.suggestions.CoverRow
import org.bookduet.suggestions.RowTaps
import org.bookduet.suggestions.RowToCome
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR

/** C8: what is new, and what of the reader's list there is to buy in their country. */
@Composable
internal fun ShopsPart(state: ShopsState, today: LocalDate, taps: RowTaps, onAgain: () -> Unit) = Rows {
    val board = state.board
    if (state.new == null && board.busy) item(key = "waiting") { RowToCome(lines = 1) }
    state.new?.let { row -> item(key = row.id) { CoverRow(row, standing = false, taps) } }
    if (state.listed.isNotEmpty()) item(key = "listed") { Heading(stringResource(R.string.row_listed)) }
    state.listed.forEach { one ->
        item(key = one.book.id) {
            val open = { taps.go(To.Book(BookRef.Elsewhere(one.book.id))) }
            PlainRow(
                one.book.title,
                Modifier.clickable(role = Role.Button, onClick = open),
                listOfNotNull(one.shop, one.price).joinToString(", "),
                start = { Cover(one.book.title, one.book.cover, width = 44.dp) }
            ) { LinkText(stringResource(R.string.see), open) }
        }
    }
    if (state.isEmpty) {
        item(key = "empty") { Note(stringResource(R.string.shops_empty)) }
    }
    item(key = "server") {
        ServerNote(board.there, board.failed, board.since, today, taps.go, onAgain, R.string.shops_need_server)
    }
    if (state.country.isNotEmpty()) {
        item(key = "country") {
            GoRow(
                stringResource(R.string.shops_in, Country.inTextOf(state.country)),
                { taps.go(To.Shops) },
                text = stringResource(R.string.change_shops),
                icon = UiR.drawable.ic_globe
            )
        }
    }
}
