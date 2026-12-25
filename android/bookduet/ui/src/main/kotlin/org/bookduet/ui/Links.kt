package org.bookduet.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource

/** Opens a web address in the reader's browser, or shows the address when the phone has none. */
@Composable
fun linkOpener(): (String) -> Unit {
    val links = LocalUriHandler.current
    val context = LocalContext.current
    val noBrowser = stringResource(R.string.no_browser)
    return { address ->
        try {
            links.openUri(address)
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, noBrowser.format(address), Toast.LENGTH_LONG).show()
        }
    }
}
