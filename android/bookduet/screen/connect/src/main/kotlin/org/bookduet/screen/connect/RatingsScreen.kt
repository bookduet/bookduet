package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.server.InfoSource
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Page
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow

/** [accounts] are the sites with a screen of their own to sign in on. */
@Composable
internal fun RatingsScreen(
    view: ServerSources.View,
    accounts: Set<String>,
    actions: RatingsActions,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val all = (view as? ServerSources.View.Known)?.all.orEmpty().filter { it.kind == InfoSource.Kind.Ratings }
    val (theirs, ours) = all.partition { it.unofficial }
    fun turn(source: InfoSource, on: Boolean) = when {
        on && source.needsLogin && !source.signedIn && source.id in accounts -> go(To.Hardcover)
        on && (source.unofficial || source.needsLogin && !source.signedIn) -> asked = source.id
        else -> actions.turn(source.id, on)
    }
    Page("I8", stringResource(R.string.ratings), onBack) {
        item { ServerNeeded(view, R.string.ratings_no_server, actions::again, go) }
        items(ours.size, key = { ours[it].id }) { RatingsRow(ours[it], ::turn) }
        if (theirs.isNotEmpty()) item { Heading(stringResource(R.string.off_until)) }
        items(theirs.size, key = { theirs[it].id }) { RatingsRow(theirs[it], ::turn) }
    }
    all.find { it.id == asked }?.let { source ->
        TurnOnSheet(source, { actions.turn(source.id, true, it) }, onClose = { asked = null })
    }
}

@Composable
private fun RatingsRow(source: InfoSource, onTurn: (InfoSource, Boolean) -> Unit) {
    val text = when {
        source.needsLogin -> if (source.signedIn) R.string.signed_in else R.string.needs_login
        source.narration -> R.string.rates_narration
        source.reactionsOnly -> R.string.reactions_only
        else -> null
    }
    SwitchRow(source.name, source.works, { onTurn(source, it) }, text = text?.let { stringResource(it) })
}

/** What turning [source] on means, before it is. One that needs the reader's own key asks for it here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TurnOnSheet(source: InfoSource, onTurnOn: (String?) -> Unit, onClose: () -> Unit) =
    // Opened half way, a small screen would hide the second answer.
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        TurnOn(source, onTurnOn, onClose)
    }

@Composable
internal fun TurnOn(source: InfoSource, onTurnOn: (String?) -> Unit, onClose: () -> Unit) {
    val key = rememberTextFieldState()
    val needsKey = source.needsLogin && !source.signedIn
    SheetContent("I9", stringResource(R.string.turn_on_which, source.name)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = Side), Arrangement.spacedBy(8.dp)) {
                if (source.unofficial) SoftText(stringResource(R.string.unofficial, source.name))
                if (needsKey) SoftText(stringResource(R.string.key_needed, source.name))
            }
            if (needsKey) SecretLine(stringResource(R.string.api_key), key)
            Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.turn_on), {
                    onTurnOn(key.text.toString().trim().ifEmpty { null })
                    onClose()
                }, enabled = !needsKey || key.text.isNotBlank())
                SoftButton(stringResource(R.string.leave_off), onClose)
            }
        }
    }
}
