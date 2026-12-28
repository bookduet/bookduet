package org.bookduet.screen.taste

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.history.Histories
import org.bookduet.nav.PastPart
import org.bookduet.nav.Period
import org.bookduet.nav.To
import org.bookduet.server.Advice
import org.bookduet.store.ImportRow
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastGiven
import org.bookduet.store.PastOutcome
import org.bookduet.ui.GoRow
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SureSheet

data class DoneShown(
    val from: String,
    val outcome: PastOutcome,
    /** While the server is asked which books they are. */
    val looking: Boolean = false,
    val asksServer: Boolean = false,
    /** What it added to the statistics. */
    val given: PastGiven = PastGiven(),
    /** Others that came with it, and still wait for the reader to say what counts. */
    val waiting: List<ImportRow> = emptyList()
) {
    val counting: Int get() = outcome.run { found + unsure + unknown }
}

@AssistedInject
class DoneModel(
    @Assisted private val import: Long,
    private val books: PastBooks,
    private val histories: Histories,
    private val recognise: Recognise,
    advice: Advice,
    app: CoroutineScope
) : Working(app) {

    val shown: StateFlow<DoneShown?> = combine(
        books.imports(),
        combine(books.outcome(import), books.given(import), ::Pair),
        recognise.running,
        advice.there
    ) { imports, (outcome, given), running, asks ->
        imports.find { it.from.id == import }?.let { row ->
            val waiting = imports.filter { !it.from.done && it.books > 0 }
            DoneShown(row.from.from, outcome, import in running, asks, given, waiting)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), null)

    fun matched(vararg matches: Match): Flow<PagingData<Past>> =
        Pager(Pages) { books.matched(import, matches.toList()) }.flow.cachedIn(viewModelScope)

    /** What the server didn't know the last time it may know by now. */
    init {
        recognise.start(import)
    }

    fun lookAgain() = recognise.start(import)

    fun undo(then: () -> Unit) = start({ histories.remove(import) }) { then() }

    @AssistedFactory
    fun interface Factory {
        fun of(import: Long): DoneModel
    }
}

/** What one can do on G12. */
interface DoneActions {
    fun check()
    fun lookAgain()
    fun open(place: To)
    fun change()
    fun undo()
    fun back()
}

@Composable
fun DoneScreen(shown: DoneShown, found: LazyPagingItems<Past>, unknown: LazyPagingItems<Past>, does: DoneActions) {
    var open by rememberSaveable { mutableStateOf<Match?>(null) }
    var sure by rememberSaveable { mutableStateOf(false) }
    fun toggle(match: Match) {
        open = match.takeIf { it != open }
    }
    val outcome = shown.outcome
    Page(
        "G12",
        stringResource(R.string.done_title),
        does::back,
        bottom = {
            MainButton(stringResource(R.string.done_suggestions), { does.open(To.Discover()) })
            SoftButton(stringResource(R.string.done_undo), { sure = true })
        }
    ) {
        item {
            val shape = pluralStringResource(R.plurals.done_shape, shown.counting, shown.counting)
            val out = pluralStringResource(R.plurals.done_out, outcome.out, outcome.out)
            Note(if (outcome.out == 0) shape else "$shape\n$out")
            if (shown.looking) {
                Note(stringResource(R.string.done_looking))
                LinearProgressIndicator(Modifier.padding(horizontal = Side))
            }
        }
        if (shown.given.finished > 0 || shown.given.millis >= HourMillis) {
            item {
                GoRow(
                    stringResource(R.string.done_statistics),
                    { does.open(To.Stats(Period.All)) },
                    text = given(shown.given)
                )
            }
        }
        part(Part(R.plurals.done_found, null, outcome.found, found), open == Match.Found) { toggle(Match.Found) }
        if (outcome.unsure > 0) {
            item {
                GoRow(pluralStringResource(R.plurals.done_unsure, outcome.unsure, outcome.unsure), does::check)
            }
        }
        part(Part(R.plurals.done_unknown, R.string.done_unknown_text, outcome.unknown, unknown), open == Match.None) {
            toggle(Match.None)
        }
        if (open == Match.None && shown.asksServer && !shown.looking) {
            item { LinkText(stringResource(R.string.done_look_again), does::lookAgain, Modifier.padding(start = 8.dp)) }
        }
        item { GoRow(stringResource(R.string.done_change), does::change) }
        items(shown.waiting, key = { "waits ${it.from.id}" }) {
            GoRow(
                stringResource(R.string.taste_from, books(it.books), it.from.from),
                { does.open(To.WhatCounts(it.from.id, PastPart.Groups)) },
                text = stringResource(R.string.counts_title)
            )
        }
    }
    if (sure) {
        SureSheet(
            stringResource(R.string.done_undo_title),
            stringResource(R.string.done_undo_text, books(shown.counting + outcome.out), shown.from),
            stringResource(R.string.done_undo_action),
            does::undo
        ) { sure = false }
    }
}

@Composable
private fun given(given: PastGiven): String {
    val hours = (given.millis / HourMillis).toInt()
    val much = listOfNotNull(
        given.finished.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.done_finished, it, it) },
        hours.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.done_hours, it, it) }
    ).joinToString()
    val year = given.since?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).year } ?: return much
    return stringResource(R.string.done_since, much, year)
}

private const val HourMillis = 3_600_000L

/** How many, and the books themselves when it is open. */
private class Part(val title: Int, val text: Int?, val count: Int, val books: LazyPagingItems<Past>)

private fun LazyListScope.part(part: Part, open: Boolean, onToggle: () -> Unit) {
    if (part.count == 0) return
    item(key = part.title) {
        PlainRow(
            pluralStringResource(part.title, part.count, part.count),
            Modifier.clickable(role = Role.Button, onClick = onToggle),
            text = part.text?.let { stringResource(it) }
        ) {
            OpenMark(open)
        }
    }
    if (open) {
        items(part.books.itemCount, part.books.itemKey { it.id }) { index ->
            part.books[index]?.let {
                PlainRow(it.title, Modifier.padding(start = 16.dp), text = it.author.ifEmpty { null })
            }
        }
    }
}
