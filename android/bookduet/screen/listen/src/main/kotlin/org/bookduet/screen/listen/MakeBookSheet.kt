package org.bookduet.screen.listen

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.library.Narrated
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.sizeText

/** Before the server reads all of [title]. [narrated] is null until it is known. */
@Composable
fun MakeBookSheet(
    title: String,
    narrated: Narrated?,
    wifiOnly: Boolean,
    onMake: (atNight: Boolean, bring: Boolean) -> Unit
) {
    var bring by rememberSaveable { mutableStateOf(true) }
    var atNight by rememberSaveable { mutableStateOf(false) }
    val voice = narrated?.run { voices.find { it.source == source && it.voice == voice } }?.name
    SheetContent("D18", stringResource(R.string.make_whole), Modifier.verticalScroll(rememberScrollState())) {
        if (voice != null) {
            SoftText(stringResource(R.string.make_about, title, voice), Modifier.padding(horizontal = Side))
        }
        val minutes = narrated?.chapters.orEmpty().filter { it.state != Narrated.State.Saved }.sumOf { it.minutes ?: 0 }
        val size = sizeText(minutes * BytesPerMinute)
        SwitchRow(
            stringResource(R.string.bring_here),
            bring,
            { bring = it },
            text = stringResource(if (wifiOnly) R.string.about_size_wifi else R.string.about_size, size),
            icon = UiR.drawable.ic_download
        )
        SwitchRow(
            stringResource(R.string.only_at_night),
            atNight,
            { atNight = it },
            text = stringResource(R.string.night_hours),
            icon = UiR.drawable.ic_clock
        )
        MainButton(
            stringResource(R.string.make_it),
            { onMake(atNight, bring) },
            Modifier.padding(horizontal = Side, vertical = 8.dp),
            enabled = voice != null
        )
    }
}

/** Opus at 32 kilobits a second, as our server sends it. */
private const val BytesPerMinute = 240_000L
