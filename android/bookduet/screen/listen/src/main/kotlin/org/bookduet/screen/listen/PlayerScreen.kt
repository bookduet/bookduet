package org.bookduet.screen.listen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.bookduet.library.Playing
import org.bookduet.ui.Cover
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn

/** What the player shows beside what plays. [sleep] says when it stops by itself. */
data class PlayerLook(val back: Int, val forward: Int, val hasText: Boolean, val sleep: String?)

interface PlayerTaps {
    fun back()
    fun menu()
    fun speed()
    fun skip(seconds: Int)
    fun playOrPause()
    fun sleepTimer()
    fun seek(atMillis: Long)
    fun chapters()
    fun bookmark()
    fun text()
    fun chooseVoice()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(now: Playing, look: PlayerLook, taps: PlayerTaps) {
    Column(Modifier.fillMaxSize().drawn("E7")) {
        TopAppBar(
            title = {},
            navigationIcon = { IconAction(UiR.drawable.ic_back, stringResource(UiR.string.back), taps::back) },
            actions = { IconAction(UiR.drawable.ic_dots, stringResource(R.string.more_options), taps::menu) }
        )
        BoxWithConstraints(Modifier.fillMaxSize().besideCutoutAndBars()) {
            val height = maxHeight
            if (maxWidth > SideBySide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = Side),
                    Arrangement.spacedBy(40.dp),
                    Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f), Alignment.Center) { BookCover(now, maxOf(height * CoverShare, 120.dp)) }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Controls(now, look, taps) }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                        .padding(horizontal = Side, vertical = 12.dp),
                    Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                    Alignment.CenterHorizontally
                ) {
                    BookCover(now, (height * CoverShare).coerceIn(120.dp, 360.dp))
                    Controls(now, look, taps)
                }
            }
        }
    }
}

@Composable
private fun BookCover(now: Playing, height: Dp) =
    Cover(now.title, now.cover, width = height * CoverShape, audio = false)

@Composable
private fun Controls(now: Playing, look: PlayerLook, taps: PlayerTaps) {
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            now.title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        SoftText(
            now.chapter ?: stringResource(R.string.getting_ready),
            Modifier.padding(top = 4.dp),
            textAlign = TextAlign.Center
        )
        now.problem?.let { Problem(it, taps::chooseVoice) }
        Spacer(Modifier.height(16.dp))
        ChapterLine(now, taps::seek)
        Spacer(Modifier.height(8.dp))
        Buttons(now, look, taps)
        look.sleep?.let { SoftText(it, Modifier.padding(top = 12.dp), textAlign = TextAlign.Center) }
        Spacer(Modifier.height(12.dp))
        Links(now, look, taps)
    }
}

@Composable
private fun Problem(text: String, onChoose: () -> Unit) {
    Column(Modifier.padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        LinkText(stringResource(R.string.choose_voice), onChoose)
    }
}

/** Where the voice is in the chapter: a whole book is too long to aim at. */
@Composable
private fun ChapterLine(now: Playing, onSeek: (Long) -> Unit) {
    val length = (now.chapterEnd - now.chapterStart).coerceAtLeast(1)
    var moved by remember(now.chapterIndex) { mutableStateOf<Float?>(null) }
    val at = moved?.let { (it * length).toLong() } ?: (now.atMillis - now.chapterStart)
    val place = stringResource(R.string.place_in_chapter)
    val said = clockText(at)
    Slider(
        value = (at.toFloat() / length).coerceIn(0f, 1f),
        onValueChange = { moved = it },
        modifier = Modifier.semantics {
            contentDescription = place
            stateDescription = said
        },
        enabled = now.isOpen,
        onValueChangeFinished = {
            moved?.let { onSeek(now.chapterStart + (it * length).toLong()) }
            moved = null
        }
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        SoftText(said)
        SoftText(stringResource(R.string.time_left, clockText(length - at)))
    }
}

@Composable
private fun Buttons(now: Playing, look: PlayerLook, taps: PlayerTaps) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        TextButton(taps::speed) { Text(speedText(now.speed.toDouble())) }
        Skip(stringResource(R.string.back_by, look.back), stringResource(R.string.skip_back), now.isOpen) {
            taps.skip(-look.back)
        }
        FilledIconButton(taps::playOrPause, Modifier.size(72.dp)) {
            Icon(
                painterResource(if (now.paused) UiR.drawable.ic_play else UiR.drawable.ic_pause),
                stringResource(if (now.paused) R.string.play else R.string.pause),
                Modifier.size(36.dp)
            )
        }
        Skip(stringResource(R.string.forward_by, look.forward), stringResource(R.string.skip_forward), now.isOpen) {
            taps.skip(look.forward)
        }
        IconAction(UiR.drawable.ic_moon, stringResource(R.string.sleep_timer), taps::sleepTimer)
    }
}

@Composable
private fun Skip(text: String, says: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick, Modifier.semantics { onClick(says, null) }, enabled) {
        Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Links(now: Playing, look: PlayerLook, taps: PlayerTaps) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        LinkText(stringResource(R.string.chapters), taps::chapters)
        if (now.isOpen) LinkText(stringResource(R.string.bookmark), taps::bookmark)
        if (look.hasText) LinkText(stringResource(R.string.show_text), taps::text)
    }
}

/** Until then its place isn't known, so there is nowhere to skip from or to mark. */
private val Playing.isOpen get() = ofMillis != null

private val SideBySide = 600.dp
private const val CoverShare = 0.42f
private const val CoverShape = 0.66f
