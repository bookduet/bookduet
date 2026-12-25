package org.bookduet.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.net.toUri
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile

/** Android's own screens, and other apps. */
internal class AndroidOutside(private val activity: ComponentActivity) : Outside {

    override fun open(address: String) = start(Intent(Intent.ACTION_VIEW, address.toUri()))

    override fun phoneSettings(action: String) = start(Intent(action))

    override val online: Flow<Boolean> = callbackFlow {
        val network = activity.getSystemService(ConnectivityManager::class.java)
        trySend(network.activeNetwork != null)
        val watch = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(false)
            }
        }
        network.registerDefaultNetworkCallback(watch)
        awaitClose { network.unregisterNetworkCallback(watch) }
    }.distinctUntilChanged()

    override suspend fun folder(): String? = ask(OpenDocumentTree(), null)?.also {
        // Without this the folder is lost when the phone restarts.
        activity.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }?.toString()

    override suspend fun file(vararg types: String): PickedFile? =
        ask(OpenDocument(), types.toList().toTypedArray())?.let { PickedFile(it.toString(), nameOf(it)) }

    override suspend fun save(name: String, type: String, bytes: ByteArray): Boolean {
        val file = ask(CreateDocument(type), name) ?: return false
        return withContext(Dispatchers.IO) {
            activity.contentResolver.openOutputStream(file)?.use { it.write(bytes) } != null
        }
    }

    override suspend fun allow(permission: String): Boolean =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ||
            ask(RequestPermission(), permission)

    private fun start(intent: Intent) = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun nameOf(file: Uri): String =
        activity.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { rows ->
            if (rows.moveToFirst()) rows.getString(0) else null
        } ?: file.lastPathSegment.orEmpty()

    private suspend fun <I, O> ask(what: ActivityResultContract<I, O>, input: I): O =
        suspendCancellableCoroutine { answer ->
            lateinit var launcher: ActivityResultLauncher<I>
            launcher = activity.activityResultRegistry.register(UUID.randomUUID().toString(), what) {
                launcher.unregister()
                answer.resume(it)
            }
            answer.invokeOnCancellation { launcher.unregister() }
            launcher.launch(input)
        }
}
