package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take
import org.bookduet.library.Opinions
import org.bookduet.library.Undo
import org.bookduet.library.history.SaidOfOthers
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.store.Others
import org.bookduet.store.PastBooks
import org.bookduet.store.plainText
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** What the reader can say of a book that is suggested, whether or not it is theirs. */
@Inject
class SuggestionSays(
    private val opinions: Opinions,
    private val said: SaidOfOthers,
    private val others: Others,
    private val past: PastBooks
) {
    suspend fun read(book: BookRef): Undo = when (book) {
        is BookRef.Yours -> opinions.finish(listOf(book.work))
        is BookRef.Elsewhere -> others.of(book.id).first()?.let { said.read(it) } ?: Undo {}
    }

    suspend fun refuse(book: BookRef): Undo = when (book) {
        is BookRef.Yours -> opinions.notMyTaste(listOf(book.work))
        is BookRef.Elsewhere -> others.of(book.id).first()?.let { said.refuse(it) } ?: Undo {}
    }

    /** How many books the reader read and didn't dislike, by the plain name of the author. */
    suspend fun likedBy(): Map<String, Int> = (past.ownSignals() + past.pastSignals())
        .filter { it.stars?.let { stars -> stars >= Liked } ?: it.finished }.distinctBy { it.same }
        .groupingBy { plainText(it.author) }.eachCount()

    private companion object {
        const val Liked = 4.0
    }
}

data class WhyState(val one: Suggestion, val likedBy: Map<String, Int>)

/** Why a book is in its row. It stays what it was when the reader hides the book. */
class WhyModel(discoveries: Discoveries, says: SuggestionSays, others: Others, place: To.WhyThis) :
    ViewModel() {
    val state: StateFlow<WhyState?> = flow {
        val book = place.book
        val same = (book as? BookRef.Elsewhere)?.let { others.of(it.id).first() }?.let { nameOf(it.title, it.author) }
        val likedBy = says.likedBy()
        emitAll(
            discoveries.row(place.row, place.yours).mapNotNull { found ->
                found?.books?.find { if (book is BookRef.Yours) it.yours?.work?.id == book.work else it.same == same }
            }.take(1).map { WhyState(it, likedBy) }
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

/** The row that is known as [id]. It stays what it was when the reader hides it. */
class RowModel(discoveries: Discoveries, id: String, yours: Boolean) : ViewModel() {
    val row: StateFlow<SuggestionRow?> =
        discoveries.row(id, yours).filterNotNull().stateIn(viewModelScope, whileShown, null)
}

/** C6 */
@Composable
internal fun WhySheet(state: WhyState, onMore: () -> Unit, onRead: () -> Unit, onRefuse: () -> Unit) {
    val one = state.one
    SheetContent("C6", title = null) {
        Row(
            Modifier.padding(horizontal = Side, vertical = 12.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically
        ) {
            Cover(one.book.title, one.cover, width = 64.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(one.book.title, style = MaterialTheme.typography.titleMedium)
                SoftText(one.book.author)
                Rating(one)
            }
        }
        Heading(stringResource(R.string.why))
        val why = listOfNotNull(reasonFor(one, state.likedBy), crowdOf(one))
        SoftText(
            if (why.isEmpty()) stringResource(R.string.why_unread) else why.joinToString(" "),
            Modifier.padding(horizontal = Side, vertical = 4.dp)
        )
        ActionRow(stringResource(R.string.more_like_this), onMore, icon = UiR.drawable.ic_search)
        ActionRow(
            stringResource(R.string.already_read),
            onRead,
            text = stringResource(R.string.rate_it),
            icon = UiR.drawable.ic_check
        )
        ActionRow(
            stringResource(R.string.not_for_me),
            onRefuse,
            text = stringResource(R.string.not_for_me_text),
            icon = UiR.drawable.ic_eye_off
        )
    }
}

/** C9 */
@Composable
internal fun RowSheet(row: SuggestionRow, onAll: () -> Unit, onGenres: () -> Unit, onHide: () -> Unit) =
    SheetContent("C9", titleOf(row)) {
        SoftText(aboutOf(row), Modifier.padding(horizontal = Side, vertical = 4.dp))
        ActionRow(stringResource(R.string.see_all), onAll, icon = UiR.drawable.ic_library)
        ActionRow(stringResource(R.string.change_genres), onGenres, icon = UiR.drawable.ic_pen)
        ActionRow(
            stringResource(R.string.hide_row),
            onHide,
            text = stringResource(R.string.hide_row_text),
            icon = UiR.drawable.ic_eye_off
        )
    }
