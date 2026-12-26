package org.bookduet.screen.reader

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bookduet.library.Hearing
import org.bookduet.nav.Go
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.book.at
import org.bookduet.store.isAudio
import org.bookduet.ui.Faded
import org.bookduet.ui.IconAction
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SoftText
import org.bookduet.ui.TopBar

/** E2: what the middle of the page brings up. While the reader is [listening], the player is below it already. */
@Composable
internal fun ReaderControls(model: ReaderModel, now: BookNow, listening: Boolean, work: Long, go: Go) {
    Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
        Surface(shadowElevation = 3.dp) {
            TopBar(now.book?.work?.title.orEmpty(), go::back) {
                TextButton({ go.to(To.PageLook(work)) }) { Text(stringResource(R.string.look_letters)) }
                IconAction(UiR.drawable.ic_search, stringResource(R.string.search), { go.to(To.SearchInBook(work)) })
                IconAction(UiR.drawable.ic_dots, stringResource(R.string.read_more), { go.to(To.ReaderMenu(work)) })
            }
        }
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 3.dp) {
            Box(if (listening) Modifier else Modifier.navigationBarsPadding(), Alignment.Center) {
                Column(Modifier.widthIn(max = 420.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
                    WhereInBook(model, now)
                    if (!listening) Sound(model, now, work, go)
                }
            }
        }
    }
}

@Composable
private fun WhereInBook(model: ReaderModel, now: BookNow) {
    val spot = now.spot ?: return
    // While the finger is on the slider it says where it would go; the page goes there when it is lifted.
    var going by remember { mutableStateOf<Float?>(null) }
    val fraction = going?.toDouble() ?: spot.start
    val chapter = if (going == null) now.chapter else now.chapters.at(fraction)
    val page = now.length?.let { stringResource(R.string.page_of, it.page(fraction), it.pages) }
        ?: stringResource(R.string.percent, percentOf(fraction))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
        Text(
            chapter?.title.orEmpty(),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        SoftText(page)
    }
    Slider(
        fraction.toFloat(),
        { going = it },
        Modifier.semantics { stateDescription = page },
        onValueChangeFinished = {
            going?.let { to ->
                model.book.leap(OpenBook.To.Fraction(to.toDouble()))
            }
            going = null
        }
    )
}

@Composable
private fun Sound(model: ReaderModel, now: BookNow, work: Long, go: Go) {
    val audio = now.book?.copies.orEmpty().filter { it.isAudio }
    val first = audio.firstOrNull()
    val hearing by model.hearing.collectAsStateWithLifecycle()
    val whyNot = (hearing as? Hearing.No)?.why
    val left = first?.minutes?.let { all -> now.spot?.let { (all * (1 - it.start)).toInt() } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(CircleShape).combinedClickable(
                enabled = whyNot == null,
                role = Role.Button,
                onLongClickLabel = stringResource(R.string.choose_narrator),
                onLongClick = { go.to(To.Narrators(work)) }
            ) { if (hearing == Hearing.OnServer) go.to(To.AiVoice(work)) else model.listen() },
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically
        ) {
            val faded = Modifier.alpha(if (whyNot == null) 1f else Faded)
            val colour = MaterialTheme.colorScheme.run { if (whyNot == null) primary else outline }
            Surface(faded, CircleShape, colour) {
                Icon(
                    painterResource(UiR.drawable.ic_play),
                    stringResource(R.string.play),
                    Modifier.padding(12.dp).size(24.dp)
                )
            }
            Column {
                Text(stringResource(R.string.listen), faded, style = MaterialTheme.typography.titleSmall)
                if (left != null) SoftText(stringResource(R.string.left, roughly(left)))
                if (whyNot != null) SoftText(stringResource(whyNot.text))
            }
        }
        first?.takeIf { audio.all { it.saved == null } }?.bytes?.let { bytes ->
            Download(bytes) {
                model.saveAudio()
                go.to(To.Downloads)
            }
        }
    }
}

@Composable
internal fun Download(bytes: Long, onClick: () -> Unit) {
    TextButton(onClick) {
        Icon(painterResource(UiR.drawable.ic_download), stringResource(R.string.download), Modifier.size(18.dp))
        Text(sizeOf(bytes), Modifier.padding(start = 6.dp))
    }
}
