package org.bookduet.screen.book

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.bookduet.server.Offer
import org.bookduet.server.Offers
import org.bookduet.server.OffersAsked
import org.bookduet.server.bookName
import org.bookduet.store.Copy
import org.bookduet.store.Work
import org.bookduet.store.isAudio
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.languageName
import org.bookduet.ui.lengthText

/** An edition a shop has. */
data class ToGet(val offer: Offer, val audio: Boolean)

data class EditionsState(
    val work: Work,
    val yours: List<Copy>,
    val sources: Map<String, String>,
    val toGet: List<ToGet> = emptyList()
)

/**
 * What of [offers] is another edition than the ones the reader has: a book under another title, such as a translation,
 * or an audiobook by another narrator. The rest is the same book again.
 */
internal fun otherEditions(work: Work, yours: List<Copy>, offers: Offers?): List<ToGet> {
    fun String.same(other: String?) = trim().equals(other?.trim(), ignoreCase = true)
    val narrators = yours.mapNotNull { it.narrator }
    val books = offers?.books.orEmpty().filter { offer -> offer.title?.let { !it.same(work.title) } ?: false }
    val sound = offers?.audiobooks.orEmpty().filter { offer ->
        offer.narrator?.let { one -> narrators.none(one::same) }
            ?: false
    }
    return books.map { ToGet(it, audio = false) } + sound.map { ToGet(it, audio = true) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EditionsViewModel(parts: BookParts, more: BookAdvice, work: Long) : ViewModel() {
    val state: StateFlow<EditionsState?> = flow {
        val first = parts.shelf.book(work).first()?.work ?: return@flow
        val offers: Flow<Offers?> = more.country.now
            .flatMapLatest { more.advice.offers(OffersAsked(first.bookName(), it)) }
            .map<_, Offers?> { it.what }.onStart { emit(null) }
        emitAll(
            combine(parts.shelf.book(work), parts.sources.connected, offers) { book, connected, told ->
                val yours = book?.copies.orEmpty().sortedWith(compareBy({ it.isAudio }, { it.saved == null }))
                EditionsState(
                    book?.work ?: first,
                    yours,
                    connected.associate { it.id to it.name },
                    otherEditions(first, yours, told)
                )
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)
}

/** D11 */
@Composable
fun EditionsScreen(state: EditionsState, onOpen: (Copy) -> Unit, onGet: (ToGet) -> Unit, onBack: () -> Unit) {
    Page("D11", stringResource(R.string.other_editions), onBack) {
        item {
            Heading(stringResource(R.string.yours))
            state.yours.forEach { copy ->
                GoRow(
                    nameOf(copy, state.work.language),
                    { onOpen(copy) },
                    text = textOf(copy, state.sources),
                    icon = if (copy.isAudio) UiR.drawable.ic_headphones else UiR.drawable.ic_book
                )
            }
        }
        if (state.toGet.isNotEmpty()) {
            item {
                Heading(stringResource(R.string.to_get))
                state.toGet.forEach { ToGetRow(it, onGet) }
            }
        }
        item { Note(stringResource(R.string.place_carries_over)) }
    }
}

/** "FB2, Русский" */
@Composable
private fun nameOf(copy: Copy, language: String?): String = if (copy.isAudio) {
    listOfNotNull(stringResource(R.string.audiobook), copy.narrator).joinToString(", ")
} else {
    listOfNotNull(copy.format.uppercase(), language?.let(::languageName)).joinToString(", ")
}

/** "Home server, 2016 edition" */
@Composable
private fun textOf(copy: Copy, sources: Map<String, String>): String {
    val where = if (copy.saved != null) stringResource(R.string.this_phone) else sources[copy.source]
    val which = copy.edition?.let { stringResource(R.string.edition, it) }
        ?: copy.minutes?.let { lengthText(it) }
        ?: copy.pages?.let { pluralStringResource(R.plurals.pages, it, it) }
    return listOfNotNull(where, which).joinToString(", ")
}

@Composable
private fun ToGetRow(toGet: ToGet, onGet: (ToGet) -> Unit) {
    val offer = toGet.offer
    ActionRow(
        (if (toGet.audio) offer.narrator else offer.title).orEmpty(),
        { onGet(toGet) },
        text = listOfNotNull(offer.name, offer.minutes?.let { lengthText(it) }).joinToString(", "),
        icon = if (toGet.audio) UiR.drawable.ic_headphones else UiR.drawable.ic_book
    ) { LinkText(stringResource(R.string.get), { onGet(toGet) }) }
}
