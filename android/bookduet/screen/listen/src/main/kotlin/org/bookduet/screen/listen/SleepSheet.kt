package org.bookduet.screen.listen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.bookduet.library.ListenChoices.EndOfChapter
import org.bookduet.ui.Chips
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SheetContent
import org.bookduet.ui.SwitchRow

/** When to stop: after so many minutes, or at the [EndOfChapter]. [left] is how many minutes that is. */
@Composable
fun SleepSheet(left: Int?, running: Boolean, onChoose: (Int?) -> Unit, fade: Boolean, onFade: (Boolean) -> Unit) {
    var other by rememberSaveable { mutableStateOf(false) }
    @Composable
    fun Row(text: String, below: String? = null, onClick: () -> Unit) =
        PlainRow(text, Modifier.clickable(role = Role.Button, onClick = onClick), below, UiR.drawable.ic_clock)

    SheetContent("E13", stringResource(R.string.stop_playing), Modifier.verticalScroll(rememberScrollState())) {
        if (running) Row(stringResource(R.string.no_timer)) { onChoose(null) }
        Row(
            stringResource(R.string.end_of_chapter),
            left?.let { stringResource(R.string.in_time, lengthText(it)) }
        ) { onChoose(EndOfChapter) }
        Often.forEach { Row(sleepName(it)) { onChoose(it) } }
        Row(stringResource(R.string.other_time)) { other = !other }
        if (other) OtherTimes(null, onChoose)
        SwitchRow(stringResource(R.string.fade_out), fade, onFade, icon = UiR.drawable.ic_moon)
    }
}

/** Which timer one tap on the lock screen starts. */
@Composable
fun UsualSleepSheet(chosen: Int, onChoose: (Int) -> Unit, fade: Boolean, onFade: (Boolean) -> Unit) {
    var other by rememberSaveable { mutableStateOf(chosen != EndOfChapter && chosen !in Often) }
    SheetContent("E13", stringResource(R.string.stop_playing), Modifier.verticalScroll(rememberScrollState())) {
        (listOf(EndOfChapter) + Often).forEach { RadioRow(sleepName(it), it == chosen, { onChoose(it) }) }
        RadioRow(stringResource(R.string.other_time), chosen in Others, { other = true })
        if (other) OtherTimes(chosen) { onChoose(it) }
        SwitchRow(stringResource(R.string.fade_out), fade, onFade)
        Note(stringResource(R.string.usual_timer_note))
    }
}

@Composable
private fun OtherTimes(chosen: Int?, onChoose: (Int) -> Unit) =
    Chips(Others, setOfNotNull(chosen), { lengthText(it) }, onChoose, wrap = true)

@Composable
internal fun sleepName(minutes: Int): String = if (minutes == EndOfChapter) {
    stringResource(R.string.end_of_chapter)
} else {
    pluralStringResource(R.plurals.after_minutes, minutes, minutes)
}

private val Often = listOf(15, 30)
private val Others = listOf(5, 10, 20, 45, 60, 90, 120)
