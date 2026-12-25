package org.bookduet.screen.taste

import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.history.Histories
import org.bookduet.server.Advice
import org.bookduet.store.Past
import org.bookduet.store.PastAuthorRow
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGroup
import org.bookduet.store.wordsToFind

/** What of one import counts: its groups, its authors and its books, with the same numbers on all three. */
@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class CountsModel(
    @Assisted val import: Long,
    @Assisted private val group: PastGroup?,
    private val books: PastBooks,
    private val histories: Histories,
    private val recognise: Recognise,
    advice: Advice,
    app: CoroutineScope
) : Working(app) {
    val text = MutableStateFlow("")
    val openAuthor = MutableStateFlow<String?>(null)

    val shown: StateFlow<CountsShown?> =
        combine(books.brought(import), books.parts(import), advice.there) { brought, parts, asks ->
            brought?.let { CountsShown(it.from, parts.sortedBy { part -> part.part }, histories.buys(it.format), asks) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), null)

    /** Undone from a screen that was opened over this one. */
    val gone: StateFlow<Boolean> = books.brought(import).map { it == null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), false)

    val authors: Flow<PagingData<PastAuthorRow>> = text.flatMapLatest { typed ->
        val (a, b, c) = wordsToFind(typed)
        Pager(Pages) { books.authors(import, a, b, c) }.flow
    }.cachedIn(viewModelScope)

    val list: Flow<PagingData<Past>> = text.flatMapLatest { typed ->
        val (a, b, c) = wordsToFind(typed)
        Pager(Pages) { books.books(import, group, a, b, c) }.flow
    }.cachedIn(viewModelScope)

    /** The books of the author that is open. */
    val opened: StateFlow<List<Past>> = openAuthor
        .flatMapLatest { author -> author?.let { books.byAuthor(import, it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), emptyList())

    fun count(part: PastGroup, counts: Boolean) = save { books.countPart(import, part, counts) }

    fun count(author: PastAuthorRow) =
        save { books.countAuthor(import, author.author, counts = author.counting < author.books) }

    fun count(book: Past) = save { books.count(listOf(book.id), !book.counts) }

    /** From now on it shapes suggestions. Then the server is asked which books these are. */
    fun use(then: () -> Unit) = start({ histories.use(import) }) {
        recognise.start(import)
        then()
    }

    private fun save(what: suspend () -> Unit) {
        viewModelScope.launch { what() }
    }

    @AssistedFactory
    fun interface Factory {
        fun of(import: Long, group: PastGroup?): CountsModel
    }
}

internal val Pages = PagingConfig(pageSize = 50, enablePlaceholders = false)
