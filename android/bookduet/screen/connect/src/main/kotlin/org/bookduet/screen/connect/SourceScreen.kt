package org.bookduet.screen.connect

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.store.Connected
import org.bookduet.ui.GoRow
import org.bookduet.ui.LinkText
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.Side
import org.bookduet.ui.SureSheet
import org.bookduet.ui.SwitchRow

@Composable
internal fun SourceScreen(view: SourceView, actions: SourceActions) {
    val connected = view.connected ?: return
    var sure by rememberSaveable { mutableStateOf(false) }
    val change = { actions.go(To.SignIn(connected.kind, connected.id)) }
    Page("I10", connected.name, actions::back) {
        item { Status(connected) }
        item {
            connected.user?.let { GoRow(stringResource(R.string.signed_in_as), change, value = it) }
            Updated(view, actions::check)
        }
        view.libraries?.let { all ->
            item {
                GoRow(
                    stringResource(R.string.libraries),
                    { actions.go(To.LibrariesToShow(connected.id)) },
                    value = stringResource(R.string.some_of, all.count { it.shown }, all.size)
                )
            }
        }
        item {
            view.uses.forEach { (use, on) -> SwitchRow(stringResource(use.title()), on, { actions.use(use, it) }) }
            GoRow(stringResource(R.string.change_login), change)
            GoRow(
                stringResource(R.string.remove_source),
                { sure = true },
                text = stringResource(R.string.remove_source_text)
            )
        }
    }
    if (sure) RemoveSheet(view, connected, actions::remove) { sure = false }
}

private fun SourceView.Use.title() = when (this) {
    SourceView.Use.Aloud -> R.string.use_aloud
    SourceView.Use.Places -> R.string.use_places
    SourceView.Use.Stats -> R.string.use_stats
}

/** Where it is, and whether it is well. */
@Composable
private fun Status(connected: Connected) {
    val trouble = Trouble.of(connected.problem)
    val address = connected.address.orEmpty().substringAfter("://")
    if (trouble != null) return Problem(address, stringResource(trouble.text))
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp),
        MaterialTheme.shapes.medium,
        MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.connected), style = MaterialTheme.typography.titleMedium)
            Text(address, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Updated(view: SourceView, onCheck: () -> Unit) {
    val at = view.connected?.checkedAt
    val title = when {
        view.checking -> stringResource(R.string.updating)
        at == null -> stringResource(R.string.never_updated)
        view.now - at < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.updated_now)
        else -> {
            val ago = DateUtils.getRelativeTimeSpanString(
                at,
                view.now,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            )
            stringResource(R.string.updated, "$ago")
        }
    }
    PlainRow(title, Modifier.clickable(role = Role.Button, onClick = onCheck)) {
        LinkText(stringResource(R.string.check_now), onCheck)
    }
}

@Composable
private fun RemoveSheet(view: SourceView, connected: Connected, onRemove: () -> Unit, onClose: () -> Unit) {
    val text = listOfNotNull(
        pluralStringResource(R.plurals.remove_books, view.books, view.books).takeIf { view.books > 0 },
        pluralStringResource(R.plurals.remove_saved, view.saved, view.saved).takeIf { view.saved > 0 },
        stringResource(R.string.remove_server)
    ).joinToString(" ")
    SureSheet(
        stringResource(R.string.remove_which, connected.name),
        text,
        stringResource(R.string.remove),
        onRemove,
        onClose
    )
}
