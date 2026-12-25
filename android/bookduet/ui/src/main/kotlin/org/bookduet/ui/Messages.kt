package org.bookduet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The short message after something was done, with a way to undo it. It outlives the screen that asked for it. */
@Stable
class Messages(private val scope: CoroutineScope) {
    internal val host = SnackbarHostState()

    fun say(text: String) = show(text, null) {}

    fun undoable(text: String, undo: String, onUndo: suspend () -> Unit) = show(text, undo, onUndo)

    /** Says [text] and lets the reader do [action] about it. */
    fun offer(text: String, action: String, onAction: suspend () -> Unit) = show(text, action, onAction)

    private fun show(text: String, action: String?, onAction: suspend () -> Unit) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val answer = host.showSnackbar(text, action, duration = SnackbarDuration.Long)
            if (answer == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

val LocalMessages = staticCompositionLocalOf<Messages> { error("No Messages given") }

@Composable
fun MessageHost(messages: Messages, modifier: Modifier = Modifier) {
    SnackbarHost(messages.host, modifier.besideCutoutAndBars()) { shown ->
        val code = if (shown.visuals.actionLabel == null) Modifier else Modifier.drawn("C12")
        Snackbar(
            code.padding(horizontal = 12.dp, vertical = 8.dp),
            action = shown.visuals.actionLabel?.let {
                { TextButton(shown::performAction) { Text(it, color = MaterialTheme.colorScheme.inversePrimary) } }
            }
        ) {
            val away = stringResource(R.string.put_away)
            Text(shown.visuals.message, Modifier.clickable(onClickLabel = away, onClick = shown::dismiss))
        }
    }
}
