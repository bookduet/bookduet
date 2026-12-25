package org.bookduet.screen.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Choice
import org.bookduet.library.DownloadChoices
import org.bookduet.library.Settings
import org.bookduet.sources.Saver
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Books
import org.bookduet.store.CopyOfWork
import org.bookduet.store.Saving
import org.bookduet.store.Savings

internal data class DownloadsView(
    val now: List<Pair<CopyOfWork, Saving>> = emptyList(),
    val saved: List<CopyOfWork> = emptyList(),
    val wifiOnly: Boolean = DownloadChoices.wifiOnly.atFirst,
    val removeFinished: Boolean = DownloadChoices.removeFinished.atFirst
) {
    val bytes get() = saved.sumOf { it.copy.bytes ?: 0 }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class DownloadsModel(
    sources: Sources,
    books: Books,
    savings: Savings,
    private val saver: Saver,
    private val settings: Settings
) : ViewModel() {

    /** What is in the reader's own folders was never downloaded. */
    private val saved = sources.connected.map { all ->
        val folders = sources.kinds.filter { it.shown.group == SourceKind.Group.Phone }.map { it.id }
        all.filter { it.kind !in folders }.map { it.id }
    }.distinctUntilChanged().flatMapLatest(books::savedFrom)

    private val now = combine(books.beingSaved(), savings.all()) { copies, savings ->
        val states = savings.associateBy { it.copy }
        copies.mapNotNull { copy -> states[copy.copy.id]?.let { copy to it } }
    }

    internal val view = combine(
        now,
        saved,
        settings.of(DownloadChoices.wifiOnly),
        settings.of(DownloadChoices.removeFinished),
        ::DownloadsView
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), DownloadsView())

    internal fun stop(copy: CopyOfWork) = viewModelScope.launch { saver.stop(copy.copy.id) }

    internal fun again(copy: CopyOfWork) = viewModelScope.launch { saver.save(listOf(copy.copy)) }

    internal fun set(rule: Choice<Boolean>, on: Boolean) = viewModelScope.launch { settings.set(rule, on) }
}
