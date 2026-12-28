package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.settled
import org.bookduet.suggestions.ReadersWays
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.countText
import org.bookduet.ui.languageName
import org.bookduet.ui.numberText

data class FilterState(
    val filter: BestFilter,
    /** The rating sites that have a list of their own. */
    val sites: List<InfoSource> = emptyList(),
    val languages: List<String> = emptyList(),
    /** Null while nobody can say. */
    val count: Int? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class FilterModel(
    lists: BestLists,
    advice: Advice,
    ways: ReadersWays,
    private val filter: KeptFilter,
    genre: String?
) : ViewModel() {
    private val sites = advice.sources().map { it.what.sources }.onStart { emit(emptyList()) }
        .settled { it.isEmpty() }
    private val count = combine(filter.order, filter.now) { order, now -> BestAsk(genre, order, now) }
        .distinctUntilChanged().flatMapLatest { ask -> lists.count(ask).onStart { emit(null) } }

    val state: StateFlow<FilterState?> =
        combine(filter.now, sites, ways.languages, count) { now, sites, languages, count ->
            FilterState(
                now,
                sites.filter { it.hasList && (it.on || it.id == now.from) },
                (languages + now.languages).distinct(),
                count
            )
        }.stateIn(viewModelScope, whileShown, null)

    fun change(how: (BestFilter) -> BestFilter) {
        viewModelScope.launch { filter.change(how) }
    }

    private val InfoSource.hasList get() = kind == InfoSource.Kind.Ratings && !reactionsOnly && !narration
}

private enum class Only { Unread, HasAudiobook, Free, Yours }

/** C4. What is chosen counts at once; the button only leads to the books. */
@Composable
internal fun FilterSheet(state: FilterState, onChange: ((BestFilter) -> BestFilter) -> Unit, onShow: () -> Unit) {
    val filter = state.filter
    SheetContent("C4", stringResource(R.string.filter)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (state.sites.isNotEmpty()) {
                Heading(stringResource(R.string.ratings_from))
                Chips(
                    listOf(null) + state.sites,
                    setOf(state.sites.find { it.id == filter.from }),
                    { it?.name ?: stringResource(R.string.all_combined) },
                    { site -> onChange { it.copy(from = site?.id) } },
                    wrap = true
                )
            }
            Heading(stringResource(R.string.language))
            Chips(
                state.languages,
                filter.languages.toSet(),
                { languageName(it) },
                { language -> onChange { it.copy(languages = it.languages.toggled(language)) } },
                wrap = true
            )
            Heading(stringResource(R.string.show))
            Chips(
                Only.entries,
                onlyOf(filter),
                { nameOf(it) },
                { only -> onChange { it.with(only) } },
                wrap = true
            )
            Heading(stringResource(R.string.at_least))
            Chips(
                Leasts,
                setOf(filter.atLeast),
                { if (it == 0) stringResource(R.string.any) else countText(it) },
                { least -> onChange { it.copy(atLeast = least) } },
                wrap = true
            )
        }
        val count = state.count
        MainButton(
            if (count == null) {
                stringResource(R.string.show_them)
            } else {
                pluralStringResource(R.plurals.show_books, count, numberText(count))
            },
            onShow,
            Modifier.padding(horizontal = Side, vertical = 12.dp)
        )
    }
}

private val Leasts = listOf(0, 100, 1_000, 10_000)

private fun onlyOf(filter: BestFilter): Set<Only> = setOfNotNull(
    Only.Unread.takeIf { filter.unread },
    Only.HasAudiobook.takeIf { filter.audio },
    Only.Free.takeIf { filter.free },
    Only.Yours.takeIf { filter.yours }
)

private fun BestFilter.with(only: Only) = when (only) {
    Only.Unread -> copy(unread = !unread)
    Only.HasAudiobook -> copy(audio = !audio)
    // No book is only free and the reader's own at once: each is a list from another place.
    Only.Free -> copy(free = !free, yours = false)
    Only.Yours -> copy(yours = !yours, free = false)
}

private fun List<String>.toggled(one: String) = if (one in this) this - one else this + one

@Composable
private fun nameOf(only: Only) = stringResource(
    when (only) {
        Only.Unread -> R.string.unread
        Only.HasAudiobook -> R.string.has_audiobook
        Only.Free -> R.string.for_free
        Only.Yours -> R.string.yours
    }
)
