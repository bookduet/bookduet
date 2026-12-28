package org.bookduet.screen.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import org.bookduet.library.ShelfBook
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.suggestions.Covers
import org.bookduet.suggestions.Rating
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.toSuggestion
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Chips
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.booksText
import org.bookduet.ui.drawn
import org.bookduet.ui.numberText

/** C5, and C13 when there is nothing. */
@Composable
internal fun SearchScreen(
    typed: String,
    state: SearchState,
    yours: LazyPagingItems<ShelfBook>,
    genres: List<String>,
    wishes: List<Wish>,
    taps: SearchTaps
) {
    val inside = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val drawing = if (typed.isNotBlank() && state.nothing) "C13" else "C5"
    val field = remember { FocusRequester() }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Not again when one comes back from a book: the keyboard would cover what was found.
        if (!asked && typed.isEmpty()) field.requestFocus()
        asked = true
    }
    Column(Modifier.fillMaxSize().drawn(drawing).windowInsetsPadding(inside).imePadding()) {
        SearchField(
            typed,
            stringResource(R.string.search_anything),
            taps.onType,
            Modifier.padding(start = Side, end = Side, top = 12.dp, bottom = 4.dp).focusRequester(field)
        )
        when {
            typed.isBlank() -> BeforeTyping(genres, wishes, taps)
            state.nothing -> Nothing(state, taps)
            else -> Results(state, yours, taps)
        }
    }
}

@Composable
private fun Results(state: SearchState, yours: LazyPagingItems<ShelfBook>, taps: SearchTaps) {
    // Of each kind a few, so that the others are in sight; the rest is a tap away.
    var open by rememberSaveable(state.text) { mutableStateOf(emptySet<Part>()) }
    fun <T> List<T>.shown(part: Part) = if (part in open) this else take(Few)
    fun LazyListScope.part(part: Part, count: Int, content: LazyListScope.() -> Unit) {
        if (count == 0) return
        item(key = part) {
            Heading(nameOf(part)) {
                if (count > Few && part !in open) LinkText(stringResource(R.string.see_all), { open = open + part })
            }
        }
        content()
    }
    Rows {
        part(Part.Yours, yours.itemCount) {
            val count = if (Part.Yours in open) yours.itemCount else minOf(yours.itemCount, Few)
            items(count, key = yours.itemKey { "yours ${it.work.id}" }) { index ->
                yours[index]?.let { book ->
                    LaunchedEffect(book.work.id) { taps.onSeen(book) }
                    OwnRow(book, taps.go)
                }
            }
        }
        part(Part.Free, state.free.size) {
            items(state.free.shown(Part.Free), key = { "free ${it.key}" }) { FreeRow(it, taps.onOpen) }
        }
        part(Part.Other, state.other.size) {
            items(state.other.shown(Part.Other), key = { "other ${it.key}" }) { OtherRow(it, taps.onOpen) }
        }
        if (state.mood.isNotEmpty()) {
            item(key = "mood") {
                Column {
                    Heading(stringResource(R.string.for_mood))
                    Covers(state.mood, taps.onOpen) { Rating(it) }
                }
            }
        }
        part(Part.Authors, state.authors.size) {
            items(state.authors.shown(Part.Authors), key = { "author ${it.author.name}" }) { AuthorRow(it, taps.go) }
        }
        part(Part.Genres, state.genres.size) {
            items(state.genres.shown(Part.Genres), key = { "genre $it" }) { genre ->
                GoRow(genre, { taps.go(To.BestOf(genre)) }, icon = UiR.drawable.ic_award)
            }
        }
        if (state.busy) item(key = "waiting") { Waiting() }
        if (state.failed) item(key = "silent") { Note(stringResource(R.string.server_silent)) }
    }
}

private enum class Part { Yours, Free, Other, Authors, Genres }

@Composable
private fun nameOf(part: Part) = stringResource(
    when (part) {
        Part.Yours -> R.string.yours
        Part.Free -> R.string.free_books
        Part.Other -> R.string.other_books
        Part.Authors -> R.string.authors
        Part.Genres -> R.string.genres
    }
)

@Composable
private fun OwnRow(book: ShelfBook, go: (To) -> Unit) = PlainRow(
    book.work.title,
    Modifier.clickable(role = Role.Button) { go(To.Book(BookRef.Yours(book.work.id))) },
    start = { Cover(book.work.title, book.work.cover, width = 44.dp) },
    below = { Rating(book.toSuggestion()) }
) { SoftText(stringResource(if (book.saved) R.string.is_on_phone else R.string.on_your_server)) }

@Composable
private fun FreeRow(one: Suggestion, onOpen: (Suggestion) -> Unit) = PlainRow(
    one.book.title,
    Modifier.clickable(role = Role.Button) { onOpen(one) },
    listOfNotNull(
        one.book.author.ifBlank { null },
        if (one.book.audio) stringResource(R.string.audiobook) else null
    ).joinToString(", "),
    start = { Cover(one.book.title, one.cover, width = 44.dp, square = one.book.audio) },
    below = one.score?.let { { Rating(one) } }
) { LinkText(stringResource(R.string.get), { onOpen(one) }) }

/** Its shops say whether it is worth a look, so they are there instead of who wrote it when they are known. */
@Composable
private fun OtherRow(one: Suggestion, onOpen: (Suggestion) -> Unit) = PlainRow(
    one.book.title,
    Modifier.clickable(role = Role.Button) { onOpen(one) },
    (
        one.book.shops.ifEmpty { listOf(one.book.author) } +
            listOfNotNull(if (one.book.audio) stringResource(R.string.book_and_audio) else null)
        ).joinToString(", "),
    below = one.score?.let { { Rating(one) } }
) { LinkText(stringResource(R.string.get), { onOpen(one) }) }

@Composable
private fun AuthorRow(one: AuthorAtHand, go: (To) -> Unit) {
    val more = one.author.books - one.yours
    GoRow(
        one.author.name,
        { go(To.Author(one.author.name)) },
        text = if (more > 0) {
            stringResource(R.string.yours_and_more, numberText(one.yours), numberText(more))
        } else {
            stringResource(R.string.yours_count, numberText(one.yours))
        },
        icon = UiR.drawable.ic_person
    )
}

/** What one likes to look for, and what was once looked for in vain. */
@Composable
private fun BeforeTyping(genres: List<String>, wishes: List<Wish>, taps: SearchTaps) = Rows {
    if (genres.isNotEmpty()) {
        item(key = "genres") {
            Column {
                Heading(stringResource(R.string.genres))
                Chips(genres, emptySet(), { it }, { taps.go(To.BestOf(it)) }, wrap = true)
            }
        }
    }
    if (wishes.isNotEmpty()) item(key = "wishes") { Heading(stringResource(R.string.remembered_title)) }
    items(wishes, key = { "wish ${it.text}" }) { wish ->
        PlainRow(
            wish.text,
            Modifier.clickable(role = Role.Button) { taps.onType(wish.text) },
            if (wish.found) stringResource(R.string.now_there, wish.text) else null,
            UiR.drawable.ic_search
        ) {
            IconAction(
                UiR.drawable.ic_close,
                stringResource(R.string.forget_it, wish.text),
                { taps.onForget(wish.text) }
            )
        }
    }
}

/** C13 */
@Composable
private fun Nothing(state: SearchState, taps: SearchTaps) = Rows {
    item { Heading(stringResource(R.string.nothing_for, state.text)) }
    item { Note(stringResource(R.string.nothing_for_text)) }
    if (!state.there || state.failed) {
        item { Note(stringResource(if (state.there) R.string.server_silent else R.string.search_needs_server)) }
    }
    if (state.meant.isNotEmpty()) item { Heading(stringResource(R.string.did_you_mean)) }
    items(state.meant) { author ->
        GoRow(
            author.name,
            { taps.go(To.Author(author.name)) },
            text = booksText(author.books),
            icon = UiR.drawable.ic_person
        )
    }
    item { Heading(stringResource(R.string.or)) }
    item {
        ActionRow(
            stringResource(R.string.remember_it),
            { taps.onRemember(state.text) },
            text = stringResource(R.string.remember_it_text),
            icon = UiR.drawable.ic_clock
        )
    }
    item {
        ActionRow(
            stringResource(R.string.search_elsewhere),
            { taps.onElsewhere(state.text) },
            text = stringResource(R.string.search_elsewhere_text),
            icon = UiR.drawable.ic_globe
        )
    }
}

private const val Few = 5
