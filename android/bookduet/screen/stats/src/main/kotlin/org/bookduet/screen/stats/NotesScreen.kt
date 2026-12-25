package org.bookduet.screen.stats

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.store.Mark
import org.bookduet.store.MarkInBook
import org.bookduet.store.MarkKind
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** The marks that fit the search, with [count] of all there are. */
data class FoundNotes(val count: Int, val marks: List<NoteOn>)

/** A mark with the reader's day it was made on. */
data class NoteOn(val found: MarkInBook, val on: LocalDate)

@Composable
internal fun NotesScreen(
    notes: FoundNotes?,
    search: String,
    today: LocalDate,
    onSearch: (String) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    Page("F6", stringResource(R.string.notes_title), onBack, actions = {
        if (notes != null && notes.count > 0) {
            IconAction(UiR.drawable.ic_import, stringResource(R.string.notes_share), { go(To.ShareNotes()) })
        }
    }) {
        if (notes == null) return@Page
        if (notes.count == 0) {
            item { Note(stringResource(R.string.notes_none)) }
            return@Page
        }
        item(key = "search") {
            SearchField(
                search,
                pluralStringResource(R.plurals.notes_search, notes.count, notes.count),
                onSearch,
                Modifier.padding(horizontal = Side, vertical = 8.dp)
            )
        }
        if (notes.marks.isEmpty()) item { Note(stringResource(R.string.notes_not_found)) }
        byBook(notes.marks, today, go)
    }
}

private fun LazyListScope.byBook(marks: List<NoteOn>, today: LocalDate, go: (To) -> Unit) {
    marks.groupBy { it.found.mark.work }.forEach { (work, those) ->
        item(key = work) { Heading(those.first().found.title) }
        items(those, key = { it.found.mark.id }) { note -> OneNote(note, today) { go(placeOf(note.found.mark)) } }
    }
}

/** Where a mark leads: the page, or the voice when it was made while listening. */
internal fun placeOf(mark: Mark): To =
    To.Read(mark.work, mark.at, copy = mark.copy.takeIf { mark.inAudio }, listen = mark.inAudio)

@Composable
private fun OneNote(note: NoteOn, today: LocalDate, onOpen: () -> Unit) {
    val mark = note.found.mark
    val resources = LocalResources.current
    val text = mark.text
    if (mark.kind == MarkKind.Bookmark || text == null) {
        PlainRow(
            resources.titleOf(mark),
            Modifier.clickable(role = Role.Button, onClick = onOpen),
            text = listOfNotNull(mark.chapter, mark.note).joinToString(". ").ifEmpty { null },
            icon = if (mark.inAudio) UiR.drawable.ic_headphones else UiR.drawable.ic_bookmark
        ) {
            if (mark.inAudio) LinkText(stringResource(R.string.notes_play), onOpen)
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = Side, vertical = 6.dp),
        Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            Modifier.fillMaxWidth(),
            MaterialTheme.shapes.medium,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onSurface
        ) { Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyLarge) }
        SoftText(lineOf(mark, note.on, today))
    }
}

/** "Глава 1, today", or "Глава 1. Note: ..." when there is one. */
@Composable
private fun lineOf(mark: Mark, on: LocalDate, today: LocalDate): String {
    val where = LocalResources.current.whereIs(mark)
    val note = mark.note
    return if (note != null) {
        listOfNotNull(where, stringResource(R.string.notes_note, note)).joinToString(". ")
    } else {
        val day = when (on) {
            today -> stringResource(R.string.notes_today)
            today.minusDays(1) -> stringResource(R.string.notes_yesterday)
            else -> dayText(on, today)
        }
        listOfNotNull(where, day).joinToString(", ")
    }
}

/** "Bookmark at 5:12:40", "Bookmark on page 38". */
internal fun Resources.titleOf(mark: Mark): String {
    val seconds = if (mark.inAudio) mark.at.toLongOrNull()?.div(MillisInSecond) else null
    return when {
        seconds != null -> getString(R.string.notes_bookmark_at, DateUtils.formatElapsedTime(seconds))
        mark.page != null -> getString(R.string.notes_bookmark_page, mark.page)
        else -> getString(R.string.notes_bookmark)
    }
}

internal fun Resources.whereIs(mark: Mark): String? =
    mark.chapter ?: mark.page?.let { getString(R.string.notes_page, it) }

private const val MillisInSecond = 1_000L
