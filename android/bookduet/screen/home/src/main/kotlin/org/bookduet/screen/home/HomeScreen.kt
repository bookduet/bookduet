package org.bookduet.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment.Companion.CenterHorizontally
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.ui.Card
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchDoor
import org.bookduet.ui.Side
import org.bookduet.ui.drawn
import org.bookduet.ui.listFromTop

/** From here on, two parts that aren't rows of covers stand side by side. */
private val TwoColumns = 700.dp

/** B1, B5 without a connection, and B16 while the reader's history is all there is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: HomeState, checking: Boolean, taps: HomeTaps) {
    LaunchedEffect(state.pieces) { taps.onSeen(state.pieces) }
    val inside = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().drawn(state.drawing).windowInsetsPadding(inside)) {
        SearchDoor(stringResource(R.string.search_everything), { taps.go(To.Search()) }, Modifier.padding(Side, 12.dp))
        PullToRefreshBox(checking, taps.onCheck, Modifier.weight(1f)) {
            BoxWithConstraints {
                val lines = state.pieces.inLines(across = if (maxWidth >= TwoColumns) 2 else 1)
                LazyColumn(
                    Modifier.fillMaxSize(),
                    listFromTop(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (!state.online) item(key = "offline") { OfflineNote() }
                    items(lines, key = { line -> line.joinToString { it.key } }) { line ->
                        Row {
                            line.forEach { piece -> Column(Modifier.weight(1f)) { PieceOnHome(piece, taps) } }
                        }
                    }
                    if (state.syncs) item(key = "syncs") { Note(stringResource(R.string.syncs_later)) }
                    item(key = "arrange") {
                        Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.Top, CenterHorizontally) {
                            LinkText(stringResource(R.string.arrange_home), { taps.go(To.ArrangeHome) })
                        }
                    }
                }
            }
        }
    }
}

private val HomeState.drawing: String
    get() = when {
        !online -> "B5"
        pieces.none { it is Piece.GoOn } && pieces.any { it is Piece.Row && it.part == HomePart.BecauseOf } -> "B16"
        else -> "B1"
    }

/** Rows of covers take the whole width. */
private fun List<Piece>.inLines(across: Int): List<List<Piece>> = fold(emptyList()) { lines, piece ->
    val last = lines.lastOrNull()
    val fits = piece !is Piece.Row && last != null && last.size < across && last.none { it is Piece.Row }
    if (fits) lines.dropLast(1) + listOf(last.orEmpty() + piece) else lines + listOf(listOf(piece))
}

@Composable
private fun OfflineNote() {
    Card(Modifier.padding(horizontal = Side)) {
        PlainRow(stringResource(R.string.offline), icon = UiR.drawable.ic_offline)
    }
}
