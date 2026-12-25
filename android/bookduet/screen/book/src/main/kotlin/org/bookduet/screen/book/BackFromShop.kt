package org.bookduet.screen.book

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.Brought
import org.bookduet.library.Undo
import org.bookduet.nav.BookRef
import org.bookduet.server.BookName
import org.bookduet.server.OffersAsked
import org.bookduet.server.Rights
import org.bookduet.server.bookName
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.numberText

data class BackState(
    val title: String,
    val cover: String?,
    /** The shops that let one save the file of this book. */
    val saving: List<String> = emptyList()
)

class BackModel(
    private val parts: BookParts,
    private val more: BookAdvice,
    private val elsewhere: ElsewhereParts,
    private val book: BookRef
) : ViewModel() {
    val state: StateFlow<BackState?> = flow {
        when (book) {
            is BookRef.Yours -> parts.shelf.book(book.work).first()?.work?.let {
                emitAll(with(it.bookName(), it.cover))
            }
            is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.let {
                emitAll(with(it.bookName(), it.cover))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private fun with(name: BookName, cover: String?): Flow<BackState> = flow {
        val offers = more.advice.offers(OffersAsked(name, more.country.now.first()))
        emitAll(
            offers.map { told ->
                (told.what.books + told.what.audiobooks).filter { it.rights != Rights.TheirAppOnly }.map { it.name }
            }.onStart { emit(emptyList()) }.map { BackState(name.title, cover, it.distinct()) }
        )
    }

    /** Read it in the shop's own app: it counts like any book that was read. */
    suspend fun read(): Undo = when (book) {
        is BookRef.Yours -> more.opinions.finish(listOf(book.work))
        is BookRef.Elsewhere -> elsewhere.others.of(book.id).first()?.let { elsewhere.said.read(it) } ?: Undo {}
    }

    /** Brings the file. When it is the book that was wanted, it takes that one's place on the reader's lists. */
    suspend fun bring(address: String, name: String): Brought {
        val brought = elsewhere.brought.bring(address, name)
        if (brought is Brought.Book && book is BookRef.Elsewhere) {
            val other = elsewhere.others.of(book.id).first() ?: return brought
            val same = more.next.yours(listOf(other.title to other.author))[0]
            if (same == brought.work) elsewhere.lists.got(book.id, brought.work)
        }
        return brought
    }
}

data class BackTaps(val onFile: () -> Unit, val onRead: () -> Unit, val onBack: () -> Unit)

/** D10 */
@Composable
internal fun BackFromShopScreen(state: BackState, shop: String, bringing: Boolean, taps: BackTaps) =
    Page("D10", stringResource(R.string.did_you_buy), taps.onBack) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically
            ) {
                Cover(state.title, state.cover, width = 72.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Text(state.title, style = MaterialTheme.typography.titleMedium)
                    SoftText(stringResource(R.string.opened_at, shop))
                }
            }
        }
        item { Heading(stringResource(R.string.bring_it)) }
        item {
            Step(1) {
                Text(stringResource(R.string.download_there), style = MaterialTheme.typography.titleMedium)
                SoftText(
                    if (state.saving.isEmpty()) {
                        stringResource(R.string.some_let_save)
                    } else {
                        pluralStringResource(
                            R.plurals.these_let_save,
                            state.saving.size,
                            ListFormatter.getInstance().format(state.saving)
                        )
                    }
                )
            }
        }
        item {
            Step(2) {
                MainButton(stringResource(R.string.choose_file), taps.onFile, enabled = !bringing)
                SoftText(stringResource(R.string.or_share_it))
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
                Arrangement.spacedBy(12.dp)
            ) {
                SoftButton(stringResource(R.string.not_yet), taps.onBack, Modifier.weight(1f))
                SoftButton(stringResource(R.string.read_in_app), taps.onRead, Modifier.weight(1.7f))
            }
        }
        item { Note(stringResource(R.string.in_their_app)) }
    }

@Composable
private fun Step(number: Int, content: @Composable ColumnScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp),
    Arrangement.spacedBy(16.dp)
) {
    Text(numberText(number), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), content = content)
}
