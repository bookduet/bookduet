package org.bookduet.screen.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.library.SkipChoices
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.Page
import org.bookduet.ui.ValueRow

/** [back] and [forward] are how far the player skips, in seconds. */
@Composable
fun ListeningScreen(back: Int, forward: Int, onBackBy: (Int) -> Unit, onForwardBy: (Int) -> Unit, onBack: () -> Unit) {
    Page("H4", stringResource(R.string.listening), onBack) {
        item {
            Skip(R.string.skip_back, back, onBackBy)
            Skip(R.string.skip_forward, forward, onForwardBy)
        }
    }
}

@Composable
private fun Skip(@StringRes title: Int, seconds: Int, onChoose: (Int) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    ValueRow(stringResource(title), stringResource(R.string.seconds_short, seconds), { choosing = true })
    if (choosing) {
        ChoiceSheet(
            stringResource(title),
            SkipChoices.all,
            seconds,
            { pluralStringResource(R.plurals.seconds, it, it) },
            onChoose
        ) { choosing = false }
    }
}
