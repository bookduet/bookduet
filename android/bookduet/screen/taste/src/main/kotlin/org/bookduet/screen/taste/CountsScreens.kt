package org.bookduet.screen.taste

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import org.bookduet.store.Past
import org.bookduet.store.PastAuthorRow
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TickRow

/** What is under and over a list of authors or books: what was typed to find one, and how many count. */
data class ListShown(val text: String, val counting: Int, val work: Work)

/** What one can do on G4. */
interface CountsActions {
    fun find(text: String)
    fun open(author: PastAuthorRow)
    fun count(author: PastAuthorRow)
    fun count(book: Past)
    fun use()
    fun back()
}

@Composable
fun AuthorsScreen(
    authors: LazyPagingItems<PastAuthorRow>,
    opened: Pair<String?, List<Past>>,
    shown: ListShown,
    does: CountsActions
) {
    Page(
        "G4",
        stringResource(R.string.counts_authors),
        does::back,
        bottom = { UseButton(shown.counting, shown.work, does::use) }
    ) {
        item { Find(shown.text, does::find) }
        items(authors.itemCount, authors.itemKey { it.author }) { index ->
            authors[index]?.let { author ->
                Column(Modifier.animateContentSize()) {
                    val open = author.author == opened.first
                    AuthorRow(author, open, { does.open(author) }, { does.count(author) })
                    if (open) {
                        ManyOf(opened.second) { BookTick(it, Modifier.padding(start = 28.dp), does) }
                    }
                }
            }
        }
        if (authors.isNothing) item { Note(stringResource(R.string.counts_nothing)) }
    }
}

/** At the end of a row that shows what is under it. */
@Composable
internal fun OpenMark(open: Boolean) = Icon(
    painterResource(UiR.drawable.ic_down),
    null,
    Modifier.rotate(if (open) HalfTurn else 0f),
    tint = MaterialTheme.colorScheme.onSurfaceVariant
)

private const val HalfTurn = 180f

/** A table without authors has all its books under one: no more of them are drawn at once than one looks through. */
@Composable
internal fun <T> ManyOf(books: List<T>, row: @Composable (T) -> Unit) {
    books.take(MostAtOnce).forEach { row(it) }
    val more = books.size - MostAtOnce
    if (more > 0) SoftText(pluralStringResource(R.plurals.counts_more, more, more), Modifier.padding(start = 28.dp))
}

private const val MostAtOnce = 100

@Composable
private fun AuthorRow(author: PastAuthorRow, open: Boolean, onOpen: () -> Unit, onCount: () -> Unit) {
    val name = author.author.ifEmpty { stringResource(R.string.counts_unknown_author) }
    val text = when {
        author.counting in 1..<author.books ->
            pluralStringResource(R.plurals.counts_some, author.books, author.counting, author.books)
        author.forChildren -> pluralStringResource(R.plurals.counts_children_of, author.books, author.books)
        else -> books(author.books)
    }
    PlainRow(
        name,
        Modifier.clickable(role = Role.Button, onClick = onOpen),
        text = text,
        start = { Tick(name, author.counting, author.books, onCount) }
    ) {
        OpenMark(open)
    }
}

/** The same screen with one book in each row: all of them, or those of one group. */
@Composable
fun BooksScreen(title: String, books: LazyPagingItems<Past>, shown: ListShown, does: CountsActions) {
    Page("G4", title, does::back, bottom = { UseButton(shown.counting, shown.work, does::use) }) {
        item { Find(shown.text, does::find) }
        items(books.itemCount, books.itemKey { it.id }) { index ->
            books[index]?.let { BookTick(it, Modifier, does, withAuthor = true) }
        }
        if (books.isNothing) item { Note(stringResource(R.string.counts_nothing)) }
    }
}

@Composable
private fun Find(text: String, onFind: (String) -> Unit) = SearchField(
    text,
    stringResource(R.string.counts_find),
    onFind,
    Modifier.padding(horizontal = Side, vertical = 8.dp)
)

@Composable
private fun BookTick(book: Past, modifier: Modifier, does: CountsActions, withAuthor: Boolean = false) = TickRow(
    book.title,
    book.counts,
    { does.count(book) },
    modifier,
    text = listOfNotNull(book.author.takeIf { withAuthor && it.isNotEmpty() }, stateOf(book)).joinToString(" · ")
)

/** What the history says of the book, or why it doesn't count. */
@Composable
private fun stateOf(book: Past): String {
    val finishedAt = book.finishedAt
    val read = when {
        finishedAt != null ->
            stringResource(R.string.counts_finished_on, DateFormat.getDateInstance().format(Date(finishedAt)))
        book.finished -> stringResource(R.string.counts_finished)
        book.opened -> stringResource(R.string.counts_opened)
        else -> stringResource(R.string.counts_never)
    }
    val stars = book.stars?.let { stringResource(R.string.counts_stars, NumberFormat.getInstance().format(it)) }
    return when {
        book.counts || !(book.opened || book.finished || book.stars != null) -> listOfNotNull(read, stars)
            .joinToString(" · ")
        else -> stringResource(R.string.counts_not_mine)
    }
}

internal val LazyPagingItems<*>.isNothing: Boolean
    get() = itemCount == 0 && loadState.refresh is LoadState.NotLoading
