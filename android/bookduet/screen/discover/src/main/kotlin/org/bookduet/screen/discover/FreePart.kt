package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.suggestions.CoverDoor
import org.bookduet.suggestions.Covers
import org.bookduet.suggestions.CoversToCome
import org.bookduet.suggestions.FreeAsk
import org.bookduet.suggestions.FreeFound
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.Rating
import org.bookduet.suggestions.coverWidth
import org.bookduet.ui.Chips
import org.bookduet.ui.EmptyScreen
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText
import org.bookduet.ui.languageName
import org.bookduet.ui.numberText

/** C7: books that are free for everyone, from all free libraries at once. */
@Composable
internal fun FreePart(state: FreeState, today: LocalDate, taps: FreeTaps) {
    if (state.libraries == 0) return NoLibraries(taps.go)
    Kinds(state, taps.onAsk)
    if (state.ask.text.isNotBlank()) return FoundGrid(state, taps)
    val books = state.loved.takeIf { state.ask.audio != true }
    val heard = state.heard.takeIf { state.ask.audio != false }
    Rows {
        books?.let { loved(R.string.free_loved, it, square = false, today, taps) }
        heard?.let { loved(R.string.free_audiobooks, it, square = true, today, taps) }
        if (books?.failed == true || heard?.failed == true) {
            item(key = "silent") { Note(stringResource(R.string.free_silent)) }
        }
        state.libraries?.let { count ->
            item(key = "libraries") {
                GoRow(
                    pluralStringResource(R.plurals.from_libraries, count, numberText(count)),
                    { taps.go(To.Shops) },
                    text = stringResource(R.string.choose_which),
                    icon = UiR.drawable.ic_library
                )
            }
        }
    }
}

private fun LazyListScope.loved(title: Int, found: FreeFound, square: Boolean, today: LocalDate, taps: FreeTaps) {
    if (found.books.isEmpty() && !found.busy) return
    item(key = title) {
        Column {
            Heading(stringResource(title))
            if (found.books.isEmpty()) CoversToCome(
                lines = 1,
                square
            ) else Covers(found.books, taps.onOpen, square) { Rating(it) }
            found.since?.takeIf { !found.busy }?.let { Note(stringResource(R.string.from_day, dayText(it, today))) }
        }
    }
}

/** Books or audiobooks, and one of the reader's languages. */
@Composable
private fun Kinds(state: FreeState, onAsk: ((FreeAsk) -> FreeAsk) -> Unit) {
    val kinds = listOf<Any?>(null, false, true)
    // With one language there is nothing to choose.
    val languages = state.languages.takeIf { it.size > 1 }.orEmpty()
    Chips(
        kinds + languages,
        setOfNotNull(state.ask.language) + state.ask.audio,
        { one ->
            when (one) {
                null -> stringResource(R.string.everything)
                false -> stringResource(R.string.books)
                true -> stringResource(R.string.audiobooks)
                else -> languageName(one as String)
            }
        },
        { one ->
            onAsk { ask ->
                when (one) {
                    is Boolean? -> ask.copy(audio = one, limit = FreeShelf.Some)
                    else -> ask.copy(language = (one as String).takeIf { it != ask.language }, limit = FreeShelf.Some)
                }
            }
        }
    )
}

@Composable
private fun FoundGrid(state: FreeState, taps: FreeTaps) {
    val found = state.found
    if (found.books.isEmpty()) {
        if (found.busy) Waiting() else Note(
            stringResource(if (found.failed) R.string.free_silent else R.string.free_none)
        )
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(coverWidth()),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Side, 12.dp, Side, 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(found.books, key = { _, one -> one.key }) { index, one ->
            if (index == found.books.lastIndex) LaunchedEffect(found.books.size, found.busy) { taps.onMore() }
            CoverDoor(one, taps.onOpen, square = one.book.audio) {
                SoftText(one.book.author)
                Rating(one)
            }
        }
        if (found.busy) item(span = { GridItemSpan(maxLineSpan) }) { Waiting() }
    }
}

@Composable
private fun NoLibraries(go: (To) -> Unit) = Column {
    EmptyScreen(
        UiR.drawable.ic_library,
        stringResource(R.string.no_libraries),
        stringResource(R.string.no_libraries_text),
        Modifier.weight(1f)
    )
    SoftButton(stringResource(R.string.choose_which), { go(To.Shops) }, Modifier.padding(Side))
}
