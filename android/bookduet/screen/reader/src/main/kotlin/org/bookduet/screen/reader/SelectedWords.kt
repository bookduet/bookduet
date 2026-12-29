package org.bookduet.screen.reader

import android.content.ClipData
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.To
import org.bookduet.screen.reader.page.Bounds
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.words.Meaning
import org.bookduet.screen.reader.words.nameOf
import org.bookduet.ui.LinkText
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SoftText
import org.bookduet.ui.besideCutoutAndBars

/**
 * E6, or E17 while a voice reads that can learn: what can be done with the selected words beside them, and what they
 * mean on the other half of the page.
 */
@Composable
internal fun SelectedWords(model: ReaderModel, words: FromPage.Selected, go: Go) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val low = words.bounds.top > Half
        Meanings(
            model.meanings,
            words.text,
            go,
            Modifier.align(if (low) Alignment.TopCenter else Alignment.BottomCenter).heightIn(
                max =
                    maxHeight * MostOfPage
            )
        )
        Actions(
            model,
            words,
            Modifier.align(
                Alignment.TopCenter
            ).offset(y = besideWords(words.bounds, maxHeight)).padding(horizontal = 12.dp)
        )
    }
}

private const val Half = 0.5
private const val MostOfPage = 0.42f
private val ActionsHeight = 72.dp

/** Above the words, or below them when there is no room. */
private fun besideWords(words: Bounds, height: Dp): Dp {
    val above = height * words.top.toFloat() - ActionsHeight
    return if (above > 0.dp) above else height * words.bottom.toFloat() + 28.dp
}

@Composable
private fun Actions(model: ReaderModel, words: FromPage.Selected, modifier: Modifier) {
    val clipboard = LocalClipboard.current
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.read_copied)
    Surface(
        modifier.widthIn(max = 420.dp),
        RoundedCornerShape(16.dp),
        MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 6.dp
    ) {
        Row(Modifier.padding(4.dp)) {
            Action(R.string.highlight, UiR.drawable.ic_drop) { model.highlight(words) }
            Action(R.string.note, UiR.drawable.ic_pen) { model.write(words) }
            Action(R.string.copy, R.drawable.ic_copy) {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", words.text))) }
                messages.say(copied)
                model.clearSelection()
            }
            // Five don't fit. Who listens goes on from another sentence with a tap on it, after a pause once it plays.
            if (model.saidWrong.offered != null) {
                Action(R.string.said_wrong, UiR.drawable.ic_voice) { model.correct() }
            } else {
                Action(R.string.listen, UiR.drawable.ic_headphones) { model.listen(words) }
            }
        }
    }
}

@Composable
private fun Action(name: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    Column(
        Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).widthIn(min = 72.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(name), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun Meanings(meanings: List<Meaning>?, words: String, go: Go, modifier: Modifier) {
    val outside = LocalOutside.current
    val messages = LocalMessages.current
    val nobody = stringResource(R.string.no_translator)
    Surface(
        modifier.widthIn(max = 640.dp).fillMaxWidth(),
        RoundedCornerShape(20.dp),
        MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp
    ) {
        Column(Modifier.besideCutoutAndBars().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    meanings?.firstOrNull()?.word ?: words,
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LinkText(stringResource(R.string.translate), { if (!outside.translate(words)) messages.say(nobody) })
                LinkText(stringResource(R.string.share), { outside.share(words) })
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(end = 12.dp)) {
                meanings?.forEach { Meaning(it) }
                if (meanings?.isEmpty() == true) {
                    SoftText(stringResource(R.string.no_meaning))
                    LinkText(stringResource(R.string.dictionaries), { go.to(To.Dictionaries) })
                }
            }
        }
    }
}

@Composable
private fun Meaning(meaning: Meaning) {
    val from = meaning.from?.let { nameOf(it) } ?: stringResource(R.string.wiktionary)
    // A link in a dictionary leads nowhere here: it isn't to open the browser.
    Text(
        AnnotatedString.fromHtml(meaning.html, linkInteractionListener = {}),
        style = MaterialTheme.typography.bodyMedium
    )
    SoftText(from, Modifier.padding(top = 2.dp, bottom = 10.dp))
}
