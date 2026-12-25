package org.bookduet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Lets the reader choose one of a few values. Every such setting looks like this. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceSheet(
    title: String,
    all: List<T>,
    chosen: T,
    name: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    onClose: () -> Unit
) {
    ModalBottomSheet(onClose) {
        SheetContent("H13", title) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                all.forEach { one ->
                    RadioRow(name(one), one == chosen, {
                        onChoose(one)
                        onClose()
                    })
                }
            }
        }
    }
}

/** Asked only before something that can't be undone. [action] says what happens, never just "OK". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SureSheet(title: String, text: String, action: String, onSure: () -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onClose) {
        SheetContent("I17", title) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Side),
                Arrangement.spacedBy(8.dp)
            ) {
                SoftText(text)
                MainButton(action, {
                    onSure()
                    onClose()
                })
                SoftButton(stringResource(R.string.keep_it), onClose)
            }
        }
    }
}
