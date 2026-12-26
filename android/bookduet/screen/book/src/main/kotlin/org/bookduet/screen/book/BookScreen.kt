package org.bookduet.screen.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.library.Score
import org.bookduet.library.toHear
import org.bookduet.library.toRead
import org.bookduet.store.Copy
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.isAudio
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.IconAction
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText
import org.bookduet.ui.lengthText
import org.bookduet.ui.percentText
import org.bookduet.ui.ratingsText
import org.bookduet.ui.scoreText
import org.bookduet.ui.sizeText

/** D1 */
@Composable
fun BookScreen(state: BookState, taps: BookTaps) {
    val book = state.book
    val menu: @Composable RowScope.() -> Unit = {
        IconAction(UiR.drawable.ic_dots, stringResource(R.string.more_options), taps.onMenu)
    }
    Page("D1", "", taps.onBack, actions = menu) {
        item { Head(book.work.title, book.work.author, book.work.cover, book.score, taps.onScore) }
        item {
            if (book.copies.isEmpty()) Note(stringResource(R.string.nowhere)) else OpenButton(state, taps.onOpen)
        }
        item {
            book.copies.toRead?.let { CopyRow(it, state.saving[it.id], taps.onEditions, taps) }
            book.copies.toHear?.let { CopyRow(it, state.saving[it.id], taps.onNarrators, taps) }
            if (book.hasText && !book.hasAudio) {
                GoRow(
                    stringResource(R.string.listen),
                    taps.onNarrators,
                    text = stringResource(R.string.listen_text),
                    icon = UiR.drawable.ic_voice,
                    whyNot = state.silent?.let { stringResource(it.text) }
                )
            }
            book.reading?.finishedOn?.let { on ->
                GoRow(
                    stringResource(R.string.finished_on, dayText(on, state.today)),
                    taps.onFinished,
                    text = book.reading?.stars?.let { pluralStringResource(R.plurals.you_gave, it, it) },
                    icon = UiR.drawable.ic_star
                )
            }
            ActionRow(stringResource(R.string.about_book), taps.onAbout, icon = UiR.drawable.ic_info)
        }
    }
}

/** The cover, the title and what readers think, in the middle. Also for a book that isn't the reader's. */
@Composable
internal fun Head(title: String, author: String, cover: String?, score: Score?, onScore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Side),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally
    ) {
        Cover(title, cover, Modifier.padding(bottom = 8.dp), width = 148.dp)
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        SoftText(author.ifBlank { stringResource(R.string.unknown_author) }, textAlign = TextAlign.Center)
        if (score != null) ScoreDoor(score, onScore)
    }
}

@Composable
private fun ScoreDoor(score: Score, onClick: () -> Unit) {
    val ratings = ratingsText(score.ratings)
    val said = scoreText(score.stars) + " " + ratings
    Row(
        Modifier.clip(RoundedCornerShape(percent = 50)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = said }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically
    ) {
        ScoreBadge(score.stars, ratings = ratings)
        Icon(painterResource(UiR.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OpenButton(state: BookState, onOpen: (listen: Boolean) -> Unit) {
    val book = state.book
    val listen = !book.hasText || (book.hasAudio && state.heardLast)
    val text = when {
        book.finished -> stringResource(R.string.open_again)
        book.started -> stringResource(R.string.continue_at, percentText(book.reading?.fraction ?: 0.0))
        else -> stringResource(if (listen) R.string.listen else R.string.read)
    }
    MainButton(text, { onOpen(listen) }, Modifier.padding(horizontal = Side, vertical = 12.dp))
}

/** The best copy to read or to hear, and at the end whether it is on the phone, or how to get it there. */
@Composable
private fun CopyRow(copy: Copy, saving: Saving?, onClick: () -> Unit, taps: BookTaps) {
    val audio = copy.isAudio
    val what = if (audio) {
        copy.minutes?.let { lengthText(it) } ?: stringResource(R.string.sound)
    } else {
        copy.format.uppercase()
    }
    ActionRow(
        stringResource(if (audio) R.string.audiobook else R.string.book),
        onClick,
        text = stringResource(if (copy.saved != null) R.string.here else R.string.on_server, what),
        icon = if (audio) UiR.drawable.ic_headphones else UiR.drawable.ic_book
    ) {
        if (copy.saved != null) {
            Icon(
                painterResource(UiR.drawable.ic_check),
                stringResource(R.string.on_this_phone),
                tint = MaterialTheme.colorScheme.primary
            )
        } else {
            SaveDoor(copy, saving, taps)
        }
    }
}

@Composable
private fun SaveDoor(copy: Copy, saving: Saving?, taps: BookTaps) {
    val total = saving?.of
    val text = when {
        saving == null -> copy.bytes?.let { sizeText(it) } ?: stringResource(R.string.save)
        saving.state == SavingState.Failed -> stringResource(R.string.save_again)
        saving.state == SavingState.Waiting || total == null || total == 0L -> stringResource(R.string.saving)
        else -> percentText(saving.bytes.toDouble() / total)
    }
    val onWay = saving != null && saving.state != SavingState.Failed
    Row(
        Modifier.clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button) { if (onWay) taps.onDownloads() else taps.onSave(copy) }
            .heightIn(min = 48.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically
    ) {
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Icon(
            painterResource(UiR.drawable.ic_download),
            if (onWay) null else stringResource(R.string.save),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}
