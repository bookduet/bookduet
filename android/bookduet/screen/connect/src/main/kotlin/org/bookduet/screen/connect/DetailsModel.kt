package org.bookduet.screen.connect

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.sources.Certificates
import org.bookduet.sources.SourceKind.ConnectionDetails

/** What is being changed, until the reader is done with it. */
@AssistedInject
class DetailsModel(
    @Assisted private val source: String?,
    private val drafts: Drafts,
    private val context: Context
) : ViewModel() {

    @AssistedFactory
    fun interface Factory {
        fun create(source: String?): DetailsModel
    }

    internal var details by mutableStateOf(ConnectionDetails())

    /** A chosen file that opens only with its password. */
    internal var locked by mutableStateOf<ByteArray?>(null)

    init {
        viewModelScope.launch { details = drafts.details(source).value }
    }

    internal suspend fun trust(outside: Outside): Boolean {
        val file =
            outside.file("application/x-x509-ca-cert", "application/pkix-cert", "application/x-pem-file", Unknown)
                ?: return true
        val certificate = read(file)?.let(Certificates::read) ?: return false
        details = details.copy(certificate = Certificates.text(certificate))
        return true
    }

    internal suspend fun choose(outside: Outside) {
        locked = read(outside.file("application/x-pkcs12", Unknown) ?: return)
    }

    internal fun unlock(password: String): Boolean {
        val client = Certificates.client(locked ?: return true, password) ?: return false
        details = details.copy(clientCertificate = client)
        locked = null
        return true
    }

    internal suspend fun keep() {
        drafts.details(source).value = details.copy(atHome = details.atHome?.trim()?.ifEmpty { null })
    }

    private suspend fun read(file: PickedFile): ByteArray? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(file.address.toUri())?.use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        // Files from a server come under many names, or none.
        const val Unknown = "application/octet-stream"
    }
}
