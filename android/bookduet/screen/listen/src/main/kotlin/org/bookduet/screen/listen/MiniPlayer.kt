package org.bookduet.screen.listen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.bookduet.library.Playing
import org.bookduet.ui.Cover
import org.bookduet.ui.IconAction
import org.bookduet.ui.R as UiR

/** What is playing, above the bar of every tab. */
@Composable
fun MiniPlayer(now: Playing, onOpen: () -> Unit, onPlayOrPause: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.open_player)
    val text = now.problem ?: now.chapter?.let {
        stringResource(R.string.chapter_left, it, lengthText(now.minutesLeft))
    } ?: stringResource(R.string.getting_ready)
    val said = stringResource(R.string.playing_now, now.title, text)
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = open, onClick = onOpen)
                // A screen reader says the first, which is all of it.
                .semantics { this[SemanticsProperties.ContentDescription] = listOf(said, open) }
                .heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically
        ) {
            Cover(now.title, now.cover, width = 30.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    now.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (now.paused) {
                IconAction(UiR.drawable.ic_play, stringResource(R.string.play), onPlayOrPause)
            } else {
                IconAction(UiR.drawable.ic_pause, stringResource(R.string.pause), onPlayOrPause)
            }
        }
    }
}
