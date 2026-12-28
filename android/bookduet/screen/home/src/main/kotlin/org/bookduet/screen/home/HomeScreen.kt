package org.bookduet.screen.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import java.text.NumberFormat
import org.bookduet.library.CloseBooks
import org.bookduet.library.Hearing
import org.bookduet.library.NextPart
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.ui.Card
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.SearchDoor
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.UnderCover
import org.bookduet.ui.countText
import org.bookduet.ui.drawn

/** From here on, what to go on with and what to begin stand side by side. */
private val TwoColumns = 700.dp

/** B1, and B5 without a connection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: HomeState, saved: LazyPagingItems<ShelfBook>, checking: Boolean, taps: HomeTaps) {
    LaunchedEffect(state) {
        taps.onSeen(
            listOfNotNull(state.last?.work) + state.nextParts.map { it.book.work } +
                (state.close?.books.orEmpty().map { it.book } + state.unread).map { it.work }
        )
    }
    val inside = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().drawn(if (state.online) "B1" else "B5").windowInsetsPadding(inside)) {
        SearchDoor(stringResource(R.string.search_everything), taps.onSearch, Modifier.padding(Side, 12.dp))
        PullToRefreshBox(checking, taps.onCheck, Modifier.weight(1f)) {
            BoxWithConstraints {
                val wide = maxWidth >= TwoColumns
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (!state.online) item { OfflineNote() }
                    if (state.unread.isNotEmpty()) {
                        item { Covers(stringResource(R.string.unread_yours), state.unread, taps, wrap = wide) }
                    }
                    if (wide) {
                        item {
                            Row {
                                Column(Modifier.weight(1f)) { GoOn(state, taps) }
                                Column(Modifier.weight(1f)) {
                                    state.close?.let { CloseCovers(it, taps, wrap = true) }
                                    if (!state.online) SavedHere(saved, state.syncs, taps)
                                }
                            }
                        }
                    } else {
                        item { GoOn(state, taps) }
                        state.close?.let { item { CloseCovers(it, taps, wrap = false) } }
                        if (!state.online) item { SavedHere(saved, state.syncs, taps) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineNote() {
    Card(Modifier.padding(horizontal = Side)) {
        PlainRow(stringResource(R.string.offline), icon = UiR.drawable.ic_offline)
    }
}

@Composable
private fun GoOn(state: HomeState, taps: HomeTaps) {
    state.last?.let {
        Heading(stringResource(R.string.go_on))
        LastBook(it, (state.hearing as? Hearing.No)?.why, taps)
    }
    if (state.nextParts.isNotEmpty()) {
        Heading(stringResource(R.string.next_in_series))
        state.nextParts.forEach { NextInSeries(it, taps) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastBook(book: ShelfBook, silent: WhySilent?, taps: HomeTaps) {
    val work = book.work
    Row(
        Modifier.fillMaxWidth().clickable { taps.onOpen(work.id) }.padding(horizontal = Side, vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Cover(work.title, work.cover, width = 104.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Column {
                Text(work.title, style = MaterialTheme.typography.titleLarge)
                SoftText(work.author)
            }
            ProgressLine((book.reading?.fraction ?: 0.0).toFloat())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // What it was last is what it most likely is now: an audiobook is listened to.
                SmallButton(stringResource(R.string.listen), book.hasAudio, UiR.drawable.ic_play, silent == null) {
                    taps.onListen(book)
                }
                if (book.hasText) {
                    SmallButton(stringResource(R.string.read), !book.hasAudio, null) { taps.onRead(work.id) }
                }
            }
            if (silent != null) SoftText(stringResource(silent.text))
        }
    }
}

@Composable
private fun SmallButton(text: String, main: Boolean, icon: Int?, enabled: Boolean = true, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(16.dp))
        Text(text)
    }
    val space = ButtonDefaults.ContentPadding
    if (main) {
        Button(onClick, enabled = enabled, contentPadding = space) { content() }
    } else {
        OutlinedButton(onClick, enabled = enabled, contentPadding = space) { content() }
    }
}

@Composable
private fun NextInSeries(part: NextPart, taps: HomeTaps) {
    val work = part.book.work
    PlainRow(
        work.title,
        Modifier.clickable { taps.onOpen(work.id) },
        text = stringResource(
            R.string.part_after,
            work.series.orEmpty(),
            NumberFormat.getInstance().format(work.seriesNumber ?: 0.0),
            part.last.title
        ),
        start = { Cover(work.title, work.cover, width = 64.dp, audio = part.book.hasAudio) },
        below = part.book.score?.let { { ScoreBadge(it.stars, Modifier.padding(top = 4.dp), countText(it.ratings)) } }
    )
}

@Composable
private fun CloseCovers(close: CloseBooks, taps: HomeTaps, wrap: Boolean) =
    Covers(stringResource(R.string.close_to, close.to.title), close.books.map { it.book }, taps, wrap)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Covers(title: String, books: List<ShelfBook>, taps: HomeTaps, wrap: Boolean) {
    Heading(title)
    if (wrap) {
        FlowRow(
            Modifier.padding(Side, 8.dp),
            Arrangement.spacedBy(12.dp),
            Arrangement.spacedBy(12.dp)
        ) { books.forEach { CoverDoor(it, taps) } }
    } else {
        LazyRow(
            contentPadding = PaddingValues(Side, 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Without keys the row stays at its start when the scores come and put another book first.
            items(books) { CoverDoor(it, taps) }
        }
    }
}

@Composable
private fun SavedHere(saved: LazyPagingItems<ShelfBook>, syncs: Boolean, taps: HomeTaps) {
    if (saved.itemCount > 0) {
        Heading(stringResource(R.string.saved_here))
        LazyRow(
            contentPadding = PaddingValues(Side, 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(saved.itemCount, key = saved.itemKey { it.work.id }) { index ->
                saved[index]?.let { CoverDoor(it, taps) }
            }
        }
    }
    if (syncs) Note(stringResource(R.string.syncs_later))
}

@Composable
private fun CoverDoor(book: ShelfBook, taps: HomeTaps) {
    val work = book.work
    Column(Modifier.width(96.dp).clickable { taps.onOpen(work.id) }, Arrangement.spacedBy(4.dp)) {
        Cover(work.title, work.cover, width = null, audio = book.hasAudio)
        UnderCover(book.score?.stars, book.unrated, end = book.score?.let { countText(it.ratings) })
    }
}
