package org.bookduet.screen.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.bookduet.library.Hearing
import org.bookduet.library.ShelfBook
import org.bookduet.library.WhySilent
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.ui.Cover
import org.bookduet.ui.Heading
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** The book the reader is in, and small ones beside it. */
@Composable
internal fun GoOn(piece: Piece.GoOn, taps: HomeTaps) {
    Heading(stringResource(R.string.go_on))
    LastBook(piece.book, (piece.hearing as? Hearing.No)?.why, taps)
    if (piece.others.isNotEmpty()) AlsoOpen(piece.others, taps.go)
}

@Composable
private fun AlsoOpen(books: List<ShelfBook>, go: (To) -> Unit) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Side, vertical = 4.dp),
    Arrangement.spacedBy(10.dp),
    Alignment.CenterVertically
) {
    SoftText(stringResource(R.string.also_open))
    books.forEach { book ->
        Cover(
            book.work.title,
            book.work.cover,
            Modifier.clickable(role = Role.Button) { go(To.Book(BookRef.Yours(book.work.id))) },
            width = 40.dp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastBook(book: ShelfBook, silent: WhySilent?, taps: HomeTaps) {
    val work = book.work
    Row(
        Modifier.fillMaxWidth().clickable { taps.go(To.Book(BookRef.Yours(work.id))) }
            .padding(horizontal = Side, vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Cover(work.title, work.cover, width = 104.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Column {
                Text(work.title, style = MaterialTheme.typography.titleLarge)
                SoftText(work.author)
            }
            ProgressLine((book.reading?.fraction ?: 0.0).toFloat())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // What it was last is what it most likely is now: an audiobook is listened to.
                SmallButton(stringResource(R.string.listen), book.hasAudio, UiR.drawable.ic_play, silent == null) {
                    taps.onListen(book)
                }
                if (book.hasText) {
                    SmallButton(stringResource(R.string.read), !book.hasAudio, null) { taps.go(To.Read(work.id)) }
                }
            }
            if (silent != null) SoftText(stringResource(silent.text))
        }
    }
}

@Composable
private fun SmallButton(text: String, main: Boolean, icon: Int?, enabled: Boolean = true, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(16.dp))
        Text(text)
    }
    val space = ButtonDefaults.ContentPadding
    if (main) {
        Button(onClick, enabled = enabled, contentPadding = space) { content() }
    } else {
        OutlinedButton(onClick, enabled = enabled, contentPadding = space) { content() }
    }
}
