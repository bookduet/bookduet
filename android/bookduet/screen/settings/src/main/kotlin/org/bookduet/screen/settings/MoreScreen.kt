package org.bookduet.screen.settings

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.bookduet.nav.To
import org.bookduet.ui.Card
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn
import org.bookduet.ui.timeText

@Composable
fun MoreScreen(now: MoreNow, go: (To) -> Unit) {
    Column(Modifier.drawn("F1")) {
        TopBar(stringResource(R.string.more))
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars()) {
            LastWeek(now) { go(To.Stats()) }
            GoRow(
                stringResource(R.string.more_notes),
                { go(To.AllNotes) },
                value = number(now.notes),
                icon = UiR.drawable.ic_bookmark
            )
            GoRow(
                stringResource(R.string.more_finished),
                { go(To.FinishedBooks) },
                value = number(now.finished),
                icon = UiR.drawable.ic_check
            )
            GoRow(stringResource(R.string.more_taste), { go(To.Taste) }, icon = UiR.drawable.ic_person)
            GoRow(
                stringResource(R.string.more_sources),
                { go(To.Sources) },
                value = if (now.sources == 0) null else {
                    pluralStringResource(R.plurals.more_connected, now.sources, now.sources)
                },
                icon = UiR.drawable.ic_folder
            )
            GoRow(
                stringResource(R.string.more_downloads),
                { go(To.Downloads) },
                value = if (now.savedBytes == 0L) null else sizeText(now.savedBytes),
                icon = UiR.drawable.ic_download
            )
            GoRow(stringResource(R.string.more_settings), { go(To.Settings) }, icon = UiR.drawable.ic_filter)
            GoRow(stringResource(R.string.about), { go(To.Help) }, icon = UiR.drawable.ic_info)
        }
    }
}

@Composable
private fun LastWeek(now: MoreNow, onClick: () -> Unit) {
    val title = stringResource(R.string.more_last_week)
    val time = timeText(now.weekMillis)
    val streak = now.streak?.let { pluralStringResource(R.plurals.more_streak, it, it) }
    Card(Modifier.padding(horizontal = Side, vertical = 8.dp)) {
        Row(
            Modifier.clickable(role = Role.Button, onClick = onClick).padding(16.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Column(Modifier.said("$title $time")) {
                    SoftText(title)
                    Text(time, style = MaterialTheme.typography.headlineSmall)
                }
                if (streak != null) SoftText(streak, Modifier.said(streak))
            }
            Icon(painterResource(UiR.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What a screen reader says here. Once one part of a row has this, it no longer reads the texts of the others. */
private fun Modifier.said(text: String) = semantics { contentDescription = text }

private fun number(count: Int): String? = if (count == 0) null else NumberFormat.getIntegerInstance().format(count)

/** "2.1 GB", as Android writes sizes. */
@Composable
private fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
