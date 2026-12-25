package org.bookduet.screen.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.bookduet.sources.Folders.Folder
import org.bookduet.store.AudioFormats
import org.bookduet.store.FormatCount
import org.bookduet.store.Refused
import org.bookduet.store.Refused.Why
import org.bookduet.ui.Card
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** [found] is null until the database has answered. */
@Composable
fun PhoneFoldersScreen(found: FoundOnPhone?, on: FolderActions, onBack: () -> Unit) {
    Page("A2", stringResource(R.string.start_phone), onBack, bottom = {
        MainButton(stringResource(R.string.folder_done), on.done)
    }) {
        item { Heading(stringResource(R.string.folders)) }
        items(found?.folders.orEmpty(), key = { it.address }) { FolderRow(it, on) }
        item {
            PlainRow(
                stringResource(R.string.folder_add),
                Modifier.clickable(role = Role.Button, onClick = on.add),
                icon = UiR.drawable.ic_add
            )
        }
        if (found == null) return@Page
        if (found.folders.isEmpty()) {
            item { Note(stringResource(R.string.folders_none)) }
        } else {
            item { FoundCard(found.formats, found.looking) }
        }
        if (found.refused.isNotEmpty()) item { RefusedRow(found.refused, on.unreadable) }
    }
}

@Composable
private fun FolderRow(folder: Folder, on: FolderActions) {
    val remove = stringResource(R.string.folder_remove_one, folder.name)
    PlainRow(
        folder.name,
        Modifier.clickable(
            onClickLabel = stringResource(R.string.folder_look),
            role = Role.Button,
            onClick = on.look
        ),
        text = if (folder.there) null else stringResource(R.string.folder_out),
        icon = if (folder.there) UiR.drawable.ic_folder else UiR.drawable.ic_alert
    ) {
        LinkText(
            stringResource(R.string.folder_remove),
            { on.remove(folder) },
            Modifier.semantics { contentDescription = remove }
        )
    }
}

@Composable
private fun FoundCard(formats: List<FormatCount>, looking: Boolean) {
    val count = formats.sumOf { it.count }
    val title = when {
        count > 0 -> counted(R.plurals.found, count)
        looking -> stringResource(R.string.looking)
        else -> stringResource(R.string.found_none)
    }
    val lines = listOfNotNull(
        if (count > 0) formatsText(formats) else stringResource(R.string.found_none_text),
        stringResource(R.string.looking).takeIf { looking && count > 0 }
    )
    Card(Modifier.padding(Side, 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            lines.forEach { SoftText(it) }
        }
    }
}

/** "120 FB2, 71 EPUB, 14 audiobooks": what is listened to counts as one, whatever its files are. */
@Composable
private fun formatsText(formats: List<FormatCount>): String {
    val (audio, text) = formats.partition { it.format in AudioFormats }
    val books = text.map { "${NumberFormat.getInstance().format(it.count)} ${it.format.uppercase()}" }
    val audiobooks = audio.sumOf { it.count }.takeIf { it > 0 }?.let { counted(R.plurals.found_audio, it) }
    return (books + listOfNotNull(audiobooks)).joinToString()
}

/** With the reason most of them share, if there is one. */
@Composable
private fun RefusedRow(refused: List<Refused>, onClick: () -> Unit) {
    val why = refused.groupingBy { it.why }.eachCount().entries.find { it.value * 2 > refused.size }?.key
    GoRow(
        counted(R.plurals.refused, refused.size),
        onClick,
        text = when (why) {
            null -> stringResource(R.string.refused_mixed)
            Why.ProtectedByAmazon -> pluralStringResource(R.plurals.refused_amazon, refused.size)
            else -> stringResource(why.text)
        },
        icon = why?.icon ?: UiR.drawable.ic_alert
    )
}

@Composable
private fun counted(what: Int, count: Int) = pluralStringResource(what, count, NumberFormat.getInstance().format(count))
