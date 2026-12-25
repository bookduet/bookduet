package org.bookduet.screen.book

import android.text.Html
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.bookduet.nav.BookRef
import org.bookduet.server.About
import org.bookduet.server.BookName
import org.bookduet.server.KnownBook
import org.bookduet.server.bookName
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.Work
import org.bookduet.ui.Chips
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.Page
import org.bookduet.ui.Side
import org.bookduet.ui.ValueRow
import org.bookduet.ui.languageName
import org.bookduet.ui.lengthText

/** A book like this one: the reader's own by [work], or one that only our server knows. */
data class AlikeBook(val title: String, val cover: String?, val work: Long?, val known: KnownBook?)

data class AboutState(
    val title: String,
    val author: String,
    val text: String? = null,
    val genres: List<String> = emptyList(),
    val pages: Int? = null,
    val minutes: Int? = null,
    val year: Int? = null,
    val language: String? = null,
    val alike: List<AlikeBook> = emptyList()
)

/** What the book says of itself comes first, then what our server adds. */
internal fun Work.about(more: About?, alike: List<AlikeBook>) = AboutState(
    title,
    author,
    plainAbout(about) ?: plainAbout(more?.text),
    genres?.lines().orEmpty().ifEmpty { more?.genres.orEmpty() },
    pages ?: more?.pages,
    minutes,
    year ?: more?.year,
    language ?: more?.language,
    alike
)

internal fun Other.about(more: About?, alike: List<AlikeBook>) = AboutState(
    title,
    author,
    plainAbout(more?.text),
    more?.genres.orEmpty(),
    more?.pages,
    year = more?.year,
    language = language ?: more?.language,
    alike = alike
)

/** Many files and servers write a description as a web page. */
internal fun plainAbout(text: String?): String? = text
    ?.let { if ('<' in it) Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString() else it }
    ?.trim()?.ifEmpty { null }

class AboutViewModel(
    private val parts: BookParts,
    private val more: BookAdvice,
    others: Others,
    book: BookRef
) : ViewModel() {
    /** Books of the reader's own. In a large library it takes seconds to find them, and the rest doesn't wait. */
    private val close: StateFlow<List<AlikeBook>> = flow {
        val work = (book as? BookRef.Yours)?.let { parts.shelf.book(it.work).first()?.work } ?: return@flow
        emit(
            more.next.closeTo(work, MostAlike)
                .map { AlikeBook(it.book.work.title, it.book.work.cover, it.book.work.id, null) }
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val state: StateFlow<AboutState?> = when (book) {
        is BookRef.Yours -> yours(book.work)
        is BookRef.Elsewhere -> elsewhere(others, book.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private fun yours(work: Long): Flow<AboutState> = flow {
        val first = parts.shelf.book(work).first()?.work ?: return@flow
        emitAll(
            combine(parts.shelf.book(work), told(first.bookName()), close) { book, about, close ->
                (book?.work ?: first).about(about, alikeOf(about).ifEmpty { close })
            }
        )
    }

    private fun elsewhere(others: Others, id: Long): Flow<AboutState> = flow {
        val other = others.of(id).first() ?: return@flow
        val name = BookName(other.title, other.author, language = other.language, key = other.key)
        emitAll(told(name).map { other.about(it, alikeOf(it)) })
    }

    private fun told(name: BookName): Flow<About?> =
        more.advice.about(name).map<_, About?> { it.what }.onStart { emit(null) }

    private suspend fun alikeOf(about: About?): List<AlikeBook> {
        val books = about?.alike.orEmpty()
        val yours = more.next.yours(books.map { it.title to it.author })
        return books.mapIndexed { index, book -> AlikeBook(book.title, book.cover, yours[index], book) }
    }

    private companion object {
        const val MostAlike = 10
    }
}

data class AboutTaps(
    val onGenre: (String) -> Unit,
    val onAuthor: (String) -> Unit,
    val onCopy: (String) -> Unit,
    val onAlike: (AlikeBook) -> Unit,
    val onBack: () -> Unit
)

/** D7 */
@Composable
fun AboutBookScreen(state: AboutState, taps: AboutTaps) {
    Page("D7", state.title, taps.onBack) {
        item {
            Text(
                state.text ?: stringResource(R.string.nothing_known),
                Modifier.padding(horizontal = Side, vertical = 8.dp)
            )
        }
        if (state.genres.isNotEmpty()) {
            item {
                Heading(stringResource(R.string.genres))
                Chips(state.genres, emptySet(), { it }, taps.onGenre, wrap = true)
            }
        }
        item { Details(state, taps) }
        if (state.alike.isNotEmpty()) {
            item {
                Heading(stringResource(R.string.alike))
                LazyRow(
                    contentPadding = PaddingValues(Side, 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.alike) { book ->
                        Cover(book.title, book.cover, Modifier.clickable { taps.onAlike(book) }, width = 96.dp)
                    }
                }
            }
        }
    }
}

/** The author leads to their books. The other lines are copied, to look for elsewhere. */
@Composable
private fun Details(state: AboutState, taps: AboutTaps) {
    Heading(stringResource(R.string.details))
    if (state.author.isNotBlank()) {
        ValueRow(stringResource(R.string.author), state.author, { taps.onAuthor(state.author) })
    }
    @Composable
    fun line(title: Int, value: String?) {
        if (value != null) ValueRow(stringResource(title), value, { taps.onCopy(value) })
    }
    line(R.string.length, lengthOf(state))
    line(R.string.first_published, state.year?.toString())
    line(R.string.language, state.language?.let(::languageName))
}

/** "312 pages, about 8 h": as long as most people take for them. */
@Composable
private fun lengthOf(state: AboutState): String? {
    val pages = state.pages ?: return state.minutes?.let { lengthText(it) }
    val time = lengthText(readingMinutes(pages))
    return stringResource(R.string.pages_about, pluralStringResource(R.plurals.pages, pages, pages), time)
}

/** From an hour on in whole hours: it is a guess, and shouldn't look like more. */
internal fun readingMinutes(pages: Int): Int {
    val minutes = (pages * MinutesForPage).roundToInt().coerceAtLeast(1)
    return if (minutes < Hour) minutes else (minutes / Hour.toDouble()).roundToInt() * Hour
}

private const val MinutesForPage = 1.5
private const val Hour = 60
