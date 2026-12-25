package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.library.DownloadChoices
import org.bookduet.nav.To
import org.bookduet.sources.R as SourcesR
import org.bookduet.store.CopyOfWork
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.isAudio
import org.bookduet.ui.Cover
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.IconAction
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.ProgressLine
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.sizeNumber
import org.bookduet.ui.sizeText

/** [free] is how many bytes the phone has left. */
@Composable
internal fun DownloadsScreen(view: DownloadsView, free: Long, actions: DownloadsActions) {
    Page("F7", stringResource(SourcesR.string.downloads), actions::back) {
        item {
            Column(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
                Text(sizeText(view.bytes), style = MaterialTheme.typography.headlineMedium)
                SoftText(stringResource(R.string.free, sizeText(free)))
            }
        }
        if (view.now.isNotEmpty()) item { Heading(stringResource(R.string.now)) }
        items(view.now.size, key = { view.now[it].second.copy }) { index ->
            val (copy, saving) = view.now[index]
            OnItsWay(copy, saving, view.wifiOnly, actions)
        }
        item { Heading(stringResource(R.string.saved)) }
        if (view.saved.isEmpty()) item { Note(stringResource(R.string.nothing_saved)) }
        items(view.saved.size, key = { "saved ${view.saved[it].copy.id}" }) { index ->
            val (copy, work) = view.saved[index]
            val facts = listOfNotNull(stringResource(kindOf(copy.isAudio)), copy.bytes?.let { sizeText(it) })
            GoRow(work.title, {
                actions.go(To.BookMenu(work.id))
            }, text = facts.reduce { kind, size -> stringResource(R.string.two_facts, kind, size) })
        }
        item {
            Heading(stringResource(R.string.rules))
            SwitchRow(stringResource(R.string.wifi_only), view.wifiOnly, {
                actions.set(DownloadChoices.wifiOnly, it)
            })
            SwitchRow(stringResource(R.string.remove_finished), view.removeFinished, {
                actions.set(DownloadChoices.removeFinished, it)
            })
        }
    }
}

private fun kindOf(audio: Boolean) = if (audio) R.string.audiobook else R.string.book

@Composable
private fun OnItsWay(copy: CopyOfWork, saving: Saving, wifiOnly: Boolean, actions: DownloadsActions) {
    val work = copy.work
    val of = saving.of
    val state = when (saving.state) {
        SavingState.Failed -> stringResource(R.string.failed)
        SavingState.Waiting -> stringResource(if (wifiOnly) R.string.waits_wifi else R.string.waits)
        SavingState.Running ->
            if (of == null) sizeText(saving.bytes)
            else stringResource(R.string.number_of, sizeNumber(saving.bytes, of), sizeText(of))
    }
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = 8.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically
    ) {
        Cover(work.title, work.cover, width = 48.dp, audio = copy.copy.isAudio)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(work.title, style = MaterialTheme.typography.titleMedium)
            SoftText(stringResource(R.string.two_facts, stringResource(kindOf(copy.copy.isAudio)), state))
            if (saving.state != SavingState.Failed && of != null && of > 0) {
                ProgressLine(saving.bytes.toFloat() / of)
            }
            if (saving.state == SavingState.Failed) {
                LinkText(stringResource(R.string.try_again), { actions.again(copy) })
            }
        }
        IconAction(UiR.drawable.ic_close, stringResource(R.string.stop_saving, work.title), { actions.stop(copy) })
    }
}
