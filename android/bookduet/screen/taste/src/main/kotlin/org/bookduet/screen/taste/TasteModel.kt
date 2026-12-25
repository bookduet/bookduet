package org.bookduet.screen.taste

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.server.ReadersTaste
import org.bookduet.store.PastBooks
import org.bookduet.store.Taste
import org.bookduet.store.Tastes

private val InWords = choice(ReadersTaste.Words, "")
private val Popular = choice(ReadersTaste.Popular, ReadersTaste.PopularAtFirst)

data class TasteShown(
    val words: String = "",
    val tastes: List<Taste> = emptyList(),
    val popular: Int = ReadersTaste.PopularAtFirst,
    /** How many books the histories have together, and where these are from. */
    val history: Pair<Int, List<String>>? = null,
    val keptOut: Int = 0
) {
    val liked: List<Taste> get() = tastes.filter { it.liked }
    val never: List<Taste> get() = tastes.filter { !it.liked }
}

@Inject
class TasteModel(private val tastes: Tastes, private val settings: Settings, books: PastBooks) : ViewModel() {

    /** Null until the phone has been asked, so that nothing flashes by. */
    val shown: StateFlow<TasteShown?> = combine(
        settings.of(InWords),
        tastes.all(),
        settings.of(Popular),
        books.imports(),
        books.keptOutCount()
    ) { words, all, popular, imports, out ->
        val done = imports.filter { it.from.done && it.books > 0 }
        val history = done.takeIf { it.isNotEmpty() }?.let {
            it.sumOf { one -> one.books } to
                it.map { one -> one.from.from }
        }
        TasteShown(words, all.sortedBy { it.id }, popular, history, out)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), null)

    fun words(text: String) {
        viewModelScope.launch { settings.set(InWords, text.trim()) }
    }

    fun popular(much: Int) {
        viewModelScope.launch { settings.set(Popular, much) }
    }

    fun remove(taste: Taste) {
        viewModelScope.launch { tastes.delete(taste.kind, taste.name) }
    }

    suspend fun putBack(taste: Taste) = tastes.put(taste)
}

/** How long a screen that is covered keeps its answers fresh. */
internal const val StaysMillis = 5_000L
