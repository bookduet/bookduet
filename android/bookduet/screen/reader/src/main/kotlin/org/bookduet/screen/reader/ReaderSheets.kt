package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import kotlinx.coroutines.launch
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.store.Mark
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.ui.LinkText
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

/** What comes up over the page by itself: a question about another device, a note being written, a way out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSheets(model: ReaderModel, now: BookNow, work: Long, go: Go) {
    val whole = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val elsewhere = now.elsewhere
    val writing = model.writing
    val leaving = model.leaving
    if (elsewhere != null && now.page != null) {
        ModalBottomSheet(model.book.places::stay, sheetState = whole) {
            TwoDevices(
                elsewhere,
                now.pageOf(elsewhere),
                now.page,
                model.book.places.today(),
                onGo = { model.book.places.goTo(elsewhere) },
                onStay = model.book.places::stay,
                onAll = { go.to(To.Devices(work)) }
            )
        }
    }
    if (writing != null) {
        val messages = LocalMessages.current
        val scope = rememberCoroutineScope()
        val removed = stringResource(R.string.highlight_removed)
        val undo = stringResource(UiR.string.undo)
        ModalBottomSheet(model::stopWriting, sheetState = whole) {
            NoteSheet(writing, { note, colour -> model.save(writing, note, colour) }) { mark ->
                model.stopWriting()
                scope.launch {
                    val back = model.book.marks.delete(mark)
                    messages.undoable(removed, undo) { back.undo() }
                }
            }
        }
    }
    if (leaving != null) {
        val outside = LocalOutside.current
        ModalBottomSheet({ model.leaving = null }) {
            Leaving(leaving) {
                outside.open(leaving)
                model.leaving = null
            }
        }
    }
}

/** E8 */
@Composable
internal fun TwoDevices(
    there: Place,
    itsPage: Int?,
    page: Int?,
    today: ZonedDateTime,
    onGo: () -> Unit,
    onStay: () -> Unit,
    onAll: () -> Unit
) {
    val device = there.deviceName ?: stringResource(R.string.another_device)
    val farther = itsPage ?: 0
    SheetContent("E8", stringResource(R.string.further_on, device)) {
        Column(Modifier.padding(horizontal = Side), Arrangement.spacedBy(8.dp)) {
            val pages = if (there.kind == PlaceKind.Audio) {
                R.string.about_page_there_and_here
            } else {
                R.string.pages_there_and_here
            }
            SoftText(stringResource(pages, farther, dayAndTime(there.seenAt, today), page ?: 0))
            MainButton(stringResource(R.string.go_to_page, farther), onGo)
            SoftButton(stringResource(R.string.stay_on_page, page ?: 0), onStay)
            LinkText(stringResource(R.string.see_devices), onAll, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

/** E14: a note about [writing], new or not. */
@Composable
internal fun NoteSheet(writing: Writing, onSave: (String, Int) -> Unit, onRemove: (Mark) -> Unit) {
    var note by rememberSaveable(writing.mark?.id) { mutableStateOf(writing.mark?.note.orEmpty()) }
    var colour by remember(writing) { mutableIntStateOf(writing.colour) }
    SheetContent("E14", stringResource(R.string.note)) {
        Column(
            Modifier.padding(horizontal = Side).verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(12.dp)
        ) {
            Text(
                writing.quote,
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedTextField(
                note,
                { note = it },
                Modifier.fillMaxWidth().heightIn(min = 112.dp),
                placeholder = { Text(stringResource(R.string.note_hint)) }
            )
            FlowRow(
                Modifier.fillMaxWidth(),
                Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Colours(colour, { colour = it })
                writing.mark?.let { mark -> LinkText(stringResource(R.string.remove_highlight), { onRemove(mark) }) }
            }
            MainButton(stringResource(R.string.save), { onSave(note, colour) })
        }
    }
}

@Composable
private fun Leaving(address: String, onOpen: () -> Unit) {
    SheetContent("", stringResource(R.string.leave_book)) {
        Column(Modifier.padding(horizontal = Side), Arrangement.spacedBy(8.dp)) {
            SoftText(address)
            MainButton(stringResource(R.string.open_in_browser), onOpen)
        }
    }
}
