package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.bookduet.library.Playing
import org.bookduet.ui.LinkText
import org.bookduet.ui.PlayButtons
import org.bookduet.ui.PlayLook
import org.bookduet.ui.PlayTaps
import org.bookduet.ui.SoftText

/** What there is to know about the recording that is heard: whether it is on the phone, or how large it is. */
sealed interface SoundFile {
    data object Saved : SoundFile

    data class OnServer(val bytes: Long) : SoundFile
}

/** What the panel shows. [now] is null while the player is still asked, [file] when a machine reads. */
data class PanelLook(val now: Playing?, val isAway: Boolean, val back: Int, val forward: Int, val file: SoundFile?)

interface PanelTaps : PlayTaps {
    fun comeBack()
    fun chooseVoice()
    fun download()
    fun downloads()
}

/** E3: what is heard, below the page it is read from. It keeps its height, as the page is laid out above it. */
@Composable
internal fun PlayingPanel(look: PanelLook, taps: PanelTaps) {
    val now = look.now
    // Large letters need two lines for some of what is said here, and room for them all the time.
    val twoLines = with(LocalDensity.current) { (MaterialTheme.typography.bodyMedium.lineHeight * 2).toDp() }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 3.dp) {
        Box(Modifier.navigationBarsPadding(), Alignment.Center) {
            Column(Modifier.widthIn(max = 420.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
                PlayButtons(
                    PlayLook(
                        now?.speed?.toDouble() ?: 1.0,
                        now?.paused == true,
                        look.back,
                        look.forward,
                        canSkip = now?.ofMillis != null,
                        stopsByItself = now?.sleep != null
                    ),
                    taps,
                    playSize = 56.dp
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = maxOf(48.dp, twoLines)),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically
                ) {
                    Where(look, taps, Modifier.weight(1f, fill = false))
                    when (look.file) {
                        SoundFile.Saved -> LinkText(stringResource(R.string.saved), taps::downloads)
                        is SoundFile.OnServer -> Download(look.file.bytes, taps::download)
                        null -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun Where(look: PanelLook, taps: PanelTaps, modifier: Modifier) {
    val problem = look.now?.problem
    when {
        problem != null -> TextButton(
            taps::chooseVoice,
            modifier,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) { Text(problem, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        look.isAway -> LinkText(stringResource(R.string.back_to_voice), taps::comeBack, modifier)
        else -> SoftText(timeLeft(look.now), modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun timeLeft(now: Playing?): String = when {
    now?.ofMillis == null -> stringResource(R.string.getting_ready)
    now.minutesLeft < 1 -> stringResource(R.string.chapter_ends)
    else -> stringResource(R.string.left_in_chapter, duration(now.minutesLeft))
}
