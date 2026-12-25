package org.bookduet.screen.connect

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.bookduet.ui.IconAction
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side

/** A line to type in. An example in it shows what is meant, and [about] says more below it. */
@Composable
internal fun Line(
    label: String,
    text: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    example: String? = null,
    about: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    fills: ContentType? = null
) = OutlinedTextField(
    text,
    onChange,
    modifier.fillMaxWidth().padding(horizontal = Side, vertical = 6.dp).filledWith(fills),
    label = { Text(label) },
    placeholder = example?.let { { Text(it) } },
    supportingText = about?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard)
)

/** For a password or a key: hidden but for the last letter, until the eye is tapped. It can't be copied from here. */
@Composable
internal fun SecretLine(
    label: String,
    text: TextFieldState,
    modifier: Modifier = Modifier,
    about: String? = null,
    fills: ContentType? = ContentType.Password
) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedSecureTextField(
        text,
        modifier.fillMaxWidth().padding(horizontal = Side, vertical = 6.dp).filledWith(fills),
        label = { Text(label) },
        supportingText = about?.let { { Text(it) } },
        textObfuscationMode = if (open) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = {
            if (open) IconAction(UiR.drawable.ic_eye_off, stringResource(R.string.hide_typed), { open = false })
            else IconAction(UiR.drawable.ic_eye, stringResource(R.string.show_typed), { open = true })
        }
    )
}

/** Lets a password manager fill it in. */
private fun Modifier.filledWith(type: ContentType?) = if (type == null) this else semantics { contentType = type }
