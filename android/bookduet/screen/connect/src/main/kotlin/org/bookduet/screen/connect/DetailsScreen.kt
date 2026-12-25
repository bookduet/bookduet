package org.bookduet.screen.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import org.bookduet.nav.LocalOutside
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.sources.addressesOf
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton

@Composable
internal fun DetailsScreen(model: DetailsModel, @StringRes noteAtHome: Int?, onBack: () -> Unit) {
    val outside = LocalOutside.current
    val messages = LocalMessages.current
    val notCertificate = stringResource(R.string.not_certificate)
    val actions = object : DetailsActions {
        override fun change(details: ConnectionDetails) {
            model.details = details
        }

        override fun trust() {
            model.viewModelScope.launch { if (!model.trust(outside)) messages.say(notCertificate) }
        }

        override fun chooseClient() {
            model.viewModelScope.launch { model.choose(outside) }
        }

        override fun done() {
            model.viewModelScope.launch {
                model.keep()
                onBack()
            }
        }
    }
    DetailsScreen(model.details, noteAtHome, actions, onBack)
    if (model.locked != null) Unlock(model::unlock) { model.locked = null }
}

@Composable
internal fun DetailsScreen(
    details: ConnectionDetails,
    @StringRes noteAtHome: Int?,
    actions: DetailsActions,
    onBack: () -> Unit
) {
    // The name of the header that is open; empty for a new one.
    var open by remember { mutableStateOf<String?>(null) }
    val home = details.atHome.orEmpty()
    Page("I15", stringResource(R.string.connection_details), onBack, bottom = {
        MainButton(
            stringResource(R.string.done),
            actions::done,
            enabled =
                home.isBlank() || addressesOf(home).isNotEmpty()
        )
    }) {
        item { Heading(stringResource(R.string.certificate)) }
        item {
            FileRow(R.string.trust_mine, R.string.trust_mine_text, details.certificate != null, actions::trust) {
                actions.change(details.copy(certificate = null))
            }
            FileRow(
                R.string.client_certificate,
                R.string.client_certificate_text,
                details.clientCertificate != null,
                actions::chooseClient
            ) { actions.change(details.copy(clientCertificate = null)) }
        }
        item { Heading(stringResource(R.string.extra_headers)) }
        items(details.headers.size) { index ->
            val name = details.headers.keys.elementAt(index)
            GoRow(name, { open = name }, value = stringResource(R.string.hidden_value))
        }
        item {
            GoRow(stringResource(R.string.add_header), { open = "" }, icon = UiR.drawable.ic_add)
            Heading(stringResource(R.string.at_home))
            Line(
                stringResource(R.string.at_home_address),
                home,
                { actions.change(details.copy(atHome = it)) },
                about = stringResource(R.string.at_home_text),
                keyboard = KeyboardType.Uri
            )
            if (home.isNotBlank() && !home.trim().startsWith("https://", ignoreCase = true)) {
                Note(stringResource(R.string.at_home_open))
                if (noteAtHome != null) Note(stringResource(noteAtHome))
            }
        }
    }
    open?.let { name ->
        HeaderSheet(
            name,
            { new -> actions.change(details.copy(headers = details.headers - name + new)) }
        ) { open = null }
    }
}

@Composable
private fun FileRow(title: Int, text: Int, chosen: Boolean, onChoose: () -> Unit, onTakeAway: () -> Unit) {
    GoRow(
        stringResource(title),
        onChoose,
        text = stringResource(text),
        value = if (chosen) stringResource(R.string.chosen) else null
    )
    if (chosen) {
        SoftButton(stringResource(R.string.take_away), onTakeAway, Modifier.padding(horizontal = Side))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeaderSheet(before: String, onSave: (Map<String, String>) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf(before) }
    val value = rememberTextFieldState()
    ModalBottomSheet(onClose) {
        SheetContent("I15 header", stringResource(R.string.header)) {
            Line(stringResource(R.string.name), name, { name = it })
            SecretLine(stringResource(R.string.header_value), value, fills = null)
            Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.save), {
                    onSave(mapOf(name.trim() to value.text.toString().trim()))
                    onClose()
                }, enabled = isHeader(name.trim(), value))
                if (before.isNotEmpty()) {
                    SoftButton(stringResource(R.string.take_away), {
                        onSave(emptyMap())
                        onClose()
                    })
                }
            }
        }
    }
}

/** What HTTP allows in one. */
private fun isHeader(name: String, value: TextFieldState) =
    name.isNotEmpty() && name.all { it in '!'..'~' && it != ':' } &&
        value.text.isNotBlank() && value.text.fitsHeader()

/** A letter that only looks like a Latin one can't be sent in a header, and is in no key. */
internal fun CharSequence.fitsHeader() = all { it in ' '..'~' }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Unlock(onTry: (String) -> Boolean, onClose: () -> Unit) {
    val password = rememberTextFieldState()
    var wrong by remember { mutableStateOf(false) }
    ModalBottomSheet(onClose) {
        SheetContent("I15 password", stringResource(R.string.client_certificate)) {
            SecretLine(
                stringResource(R.string.certificate_password),
                password,
                about = if (wrong) stringResource(R.string.certificate_password_wrong) else null,
                fills = null
            )
            MainButton(
                stringResource(R.string.use_it),
                { wrong = !onTry(password.text.toString()) },
                Modifier.padding(horizontal = Side)
            )
        }
    }
}
