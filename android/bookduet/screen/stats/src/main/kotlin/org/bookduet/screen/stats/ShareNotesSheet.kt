package org.bookduet.screen.stats

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.bookduet.store.MarkKind
import org.bookduet.ui.Chips
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SheetContent

/** Which notes and as what. [work] is the book to begin with. A tap shares a file, the icon beside it keeps one. */
@Composable
internal fun ShareNotesSheet(
    notes: List<NoteOn>,
    work: Long?,
    onShare: (NotesFormat, List<NoteOn>) -> Unit,
    onSave: (NotesFormat, List<NoteOn>) -> Unit
) {
    var chosen by rememberSaveable { mutableStateOf(work) }
    val some = if (chosen == null) notes else notes.filter { it.found.mark.work == chosen }
    SheetContent("F11", pluralStringResource(R.plurals.notes_share_title, some.size, some.size)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Heading(stringResource(R.string.notes_from))
            Chips(
                listOf(false, true),
                setOf(chosen != null),
                { stringResource(if (it) R.string.notes_one_book else R.string.notes_all_books) },
                { one -> chosen = if (one) chosen ?: notes.firstOrNull()?.found?.mark?.work else null },
                wrap = true
            )
            if (chosen != null) {
                notes.distinctBy { it.found.mark.work }.forEach { book ->
                    val id = book.found.mark.work
                    RadioRow(book.found.title, id == chosen, { chosen = id })
                }
            }
            Heading(stringResource(R.string.notes_as))
            FormatRow(R.string.notes_text, R.string.notes_text_about, { onShare(NotesFormat.Plain, some) }) {
                onSave(NotesFormat.Plain, some)
            }
            FormatRow(R.string.notes_markdown, R.string.notes_markdown_about, {
                onShare(NotesFormat.Markdown, some)
            }) { onSave(NotesFormat.Markdown, some) }
            FormatRow(R.string.notes_csv, R.string.notes_csv_about, { onShare(NotesFormat.Csv, some) }) {
                onSave(NotesFormat.Csv, some)
            }
        }
    }
}

@Composable
private fun FormatRow(name: Int, about: Int, onShare: () -> Unit, onSave: () -> Unit) {
    val title = stringResource(name)
    PlainRow(
        title,
        Modifier.clickable(role = Role.Button, onClick = onShare),
        stringResource(about),
        UiR.drawable.ic_file
    ) { IconAction(UiR.drawable.ic_download, stringResource(R.string.notes_save, title), onSave) }
}

/** [notes] in words, ready to be written. */
internal fun Resources.linesOf(notes: List<NoteOn>): List<NoteLine> = notes.map { (found, on) ->
    val mark = found.mark
    val text = mark.text?.takeIf { mark.kind == MarkKind.Highlight }
    NoteLine(
        book = found.title,
        author = found.author,
        text = text ?: titleOf(mark),
        quoted = text != null,
        note = mark.note,
        where = whereIs(mark),
        page = mark.page,
        on = on,
        day = dateText(on, "dMMMMyyyy")
    )
}

/** What a file of [notes] is called. */
internal fun Resources.nameOf(notes: List<NoteOn>): String {
    val title = notes.map { it.found.title }.distinct().singleOrNull()
    return if (title == null) getString(R.string.notes_file) else getString(R.string.notes_file_of, title)
}
