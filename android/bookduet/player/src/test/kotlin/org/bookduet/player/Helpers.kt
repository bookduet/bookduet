package org.bookduet.player

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.robolectric.Shadows.shadowOf

/** One of the files `scripts/bookduet/make_audio.py` writes, as a file of the phone. */
internal fun audio(name: String): File {
    val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, name)
    checkNotNull(
        Line::class.java.getResourceAsStream("/audio/$name")
    ).use { from -> file.outputStream().use(from::copyTo) }
    return file
}

/** Runs [what] while the main thread goes on, as the player needs it to. */
internal fun <T> waitFor(what: suspend CoroutineScope.() -> T): T {
    val scope = CoroutineScope(Dispatchers.IO)
    val asked = scope.async(block = what)
    soon("an answer") { asked.isCompleted }
    @Suppress("OPT_IN_USAGE")
    return asked.getCompleted().also { scope.cancel() }
}

internal fun soon(what: String, isSo: () -> Boolean) {
    // Long enough for a machine that runs all other tests meanwhile.
    val end = System.nanoTime() + 30_000_000_000
    while (!isSo()) {
        check(System.nanoTime() < end) { "Waited in vain for $what" }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(2)
    }
}
