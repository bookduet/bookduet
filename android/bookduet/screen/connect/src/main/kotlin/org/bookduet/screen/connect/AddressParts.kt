package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.defaultPort
import org.bookduet.sources.addressesOf
import org.bookduet.ui.Note
import org.bookduet.ui.ValueRow

/** What the app understands of a typed address, so that a mistake in the port or the path is seen at once. */
internal data class AddressParts(
    val host: String,
    val port: Int,
    val usualPort: Boolean,
    val path: String?,
    val open: Boolean
) {
    companion object {
        fun of(typed: String): AddressParts? = addressesOf(typed).firstOrNull()?.let {
            AddressParts(it.host, it.port, it.port == defaultPort(it.scheme), it.path(), !it.isHttps)
        }

        private fun HttpUrl.path() = encodedPath.takeIf { it != "/" }
    }
}

@Composable
internal fun AddressParts.Rows() = Column {
    ValueRow(stringResource(R.string.part_server), host, null)
    ValueRow(
        stringResource(R.string.part_port),
        if (usualPort) stringResource(R.string.part_usual_port, port) else "$port",
        null
    )
    ValueRow(stringResource(R.string.part_path), path ?: stringResource(R.string.part_none), null)
    if (open) Note(stringResource(R.string.not_encrypted))
}
