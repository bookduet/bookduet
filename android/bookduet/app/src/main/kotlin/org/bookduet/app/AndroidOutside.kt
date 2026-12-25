package org.bookduet.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.OutputStream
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
@Suppress("TooManyFunctions") // One for each question of [Outside].
internal class AndroidOutside(private val activity: ComponentActivity) : Outside {

    override fun open(address: String) = start(Intent(Intent.ACTION_VIEW, address.toUri()))

    override fun phoneSettings(action: String) = 
        start(Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))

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
    override fun share(text: String) {
        start(Intent.createChooser(plain(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text), null))
    }

    /** Few phones have an app for the first, and those of the second offer themselves for selected words. */
    override fun translate(text: String) = start(Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, text)) ||
        start(
            plain(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        )

    private fun plain(action: String) = Intent(action).setType("text/plain")

    override suspend fun folder(): String? = ask(OpenDocumentTree(), null)?.also {
        // Without this the folder is lost when the phone restarts.
        activity.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }?.toString()

    override suspend fun file(vararg types: String): PickedFile? =
        ask(OpenDocument(), types.toList().toTypedArray())?.let { PickedFile(it.toString(), nameOf(it)) }

    override suspend fun save(name: String, type: String, bytes: ByteArray): Boolean =
        save(name, type) { it.write(bytes) }

    override suspend fun save(name: String, type: String, write: suspend (OutputStream) -> Unit): Boolean {
        val file = ask(CreateDocument(type), name) ?: return false
        return withContext(Dispatchers.IO) {
            // "t": a file that is written over leaves nothing of its old end.
            activity.contentResolver.openOutputStream(file, "wt")?.use { write(it) } != null
        }
    }

    override suspend fun share(name: String, type: String, bytes: ByteArray): Boolean {
        val file = withContext(Dispatchers.IO) {
            // What was shared before has been read by now.
            val folder = activity.cacheDir.resolve("shared").apply { deleteRecursively() }.apply { mkdirs() }
            folder.resolve(name).apply { writeBytes(bytes) }
        }
        val address = FileProvider.getUriForFile(activity, "${activity.packageName}.shared", file)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, address)
            .putExtra(Intent.EXTRA_TITLE, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser passes the permission on only for what is in the clip.
        send.clipData = ClipData.newUri(activity.contentResolver, name, address)
        return start(Intent.createChooser(send, null))
    }
    override fun free() = StatFs(activity.filesDir.path).availableBytes

    override suspend fun allow(permission: String): Boolean =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ||
            ask(RequestPermission(), permission)

    override fun refused(permission: String) = activity.shouldShowRequestPermissionRationale(permission)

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
