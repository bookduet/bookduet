package org.bookduet.nav

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.EntryProviderScope
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Moves between places. */
interface Go {
    /** Where [back] leads. Null when it leads out of the app. */
    val below: To?

    /** Opens [place] over what is shown. A [To.Tab] is switched to instead. */
    fun to(place: To)

    fun back()

    /** Leaves what is shown for [place], so that the way back skips it. */
    fun instead(place: To)
}

/** Listens to [work]: with its page when it has a text, else with the player alone. */
fun Go.listen(work: Long, hasText: Boolean) = to(if (hasText) To.Read(work, listen = true) else To.Player(work))

/** The screens of one area. Each area adds its own to the app's set, so that adding one changes no list. */
interface Screens {
    fun EntryProviderScope<To>.screens(go: Go)
}

/** What a screen can ask of the world outside the app. Tests answer in its place. */
interface Outside {
    /** Opens [address] in the browser, or another app that knows it. False when the phone has none. */
    fun open(address: String): Boolean

    /** Lets the reader choose a folder to read from now on. Null when they don't. */
    suspend fun folder(): String?

    /** Lets the reader choose a file of one of the [types]. Null when they don't. */
    suspend fun file(vararg types: String): PickedFile?

    /** Lets the reader say where to keep a file, and writes [bytes] there. False when they don't. */
    suspend fun save(name: String, type: String, bytes: ByteArray): Boolean

    /** Lets the reader give a file with [bytes] to another app. False when none takes it. */
    suspend fun share(name: String, type: String, bytes: ByteArray): Boolean
    /** The same for a file too large to have in memory: [write] is given where to write it. */
    suspend fun save(name: String, type: String, write: suspend (OutputStream) -> Unit): Boolean =
        save(name, type, ByteArrayOutputStream().also { write(it) }.toByteArray())

    /** Opens a screen of the phone's own settings, such as `Settings.ACTION_WIFI_SETTINGS`. */
    fun phoneSettings(action: String): Boolean

    /** How many bytes are free for books on this phone. */
    fun free(): Long
    /** Hands [text] to another app of the reader's choice. */
    fun share(text: String)

    /** Has another app on the phone translate [text]. False when there is none that can. */
    fun translate(text: String): Boolean

    /** Asks for a permission of Android's. */
    suspend fun allow(permission: String): Boolean

    /** Whether the reader has once refused it. */
    fun refused(permission: String): Boolean = false

    /** Whether the phone has a connection now, and each time that changes. */
    val online: Flow<Boolean> get() = flowOf(true)
}

/** A file chosen outside the app: [address] is what `ContentResolver` opens. */
data class PickedFile(val address: String, val name: String)

val LocalOutside = staticCompositionLocalOf<Outside> { error("No Outside given") }
