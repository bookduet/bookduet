package org.bookduet.screen.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.bookduet.library.WhySilent
import org.bookduet.nav.BookRef
import org.bookduet.nav.ContentsPart
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.store.isAudio
import org.bookduet.ui.GoRow
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent

/** E10 */
@Composable
internal fun ReaderMenuSheet(
    now: BookNow,
    work: Long,
    checked: Long?,
    silent: WhySilent?,
    onBookmark: () -> Unit,
    go: (To) -> Unit
) {
    val marked = now.spot?.bookmarks?.isNotEmpty() == true
    val audio = now.book?.copies?.any { it.isAudio } == true
    SheetContent("E10", null) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GoRow(stringResource(R.string.contents), { go(To.Contents(work)) }, icon = UiR.drawable.ic_text)
            PlainRow(
                stringResource(if (marked) R.string.remove_bookmark else R.string.bookmark_page),
                Modifier.clickable(role = Role.Button, onClick = onBookmark),
                icon = UiR.drawable.ic_bookmark
            )
            GoRow(
                stringResource(R.string.notes_and_bookmarks),
                { go(To.Contents(work, ContentsPart.Notes)) },
                icon = UiR.drawable.ic_pen
            )
            GoRow(
                stringResource(R.string.other_devices),
                { go(To.Devices(work)) },
                text = checked?.let { checkedText(it) },
                icon = UiR.drawable.ic_phone
            )
            GoRow(
                stringResource(R.string.listen_with),
                { go(To.Narrators(work)) },
                value = stringResource(if (audio) R.string.audiobook else R.string.computer_voice),
                icon = UiR.drawable.ic_headphones,
                whyNot = silent?.let { stringResource(it.text) }
            )
            GoRow(stringResource(R.string.page_settings), { go(To.PageSettings) }, icon = UiR.drawable.ic_sun)
            GoRow(
                stringResource(R.string.about_book),
                { go(To.AboutBook(BookRef.Yours(work))) },
                icon = UiR.drawable.ic_info
            )
        }
    }
}

/** [minutes] since a server was asked. */
@Composable
private fun checkedText(minutes: Long): String = if (minutes < 1) {
    stringResource(R.string.checked_now)
} else {
    stringResource(R.string.checked, duration(minutes.toInt()))
}
