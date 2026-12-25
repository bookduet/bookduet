package org.bookduet.nav

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.EntryProviderScope

/** Moves between places. */
interface Go {
    /** Opens [place] over what is shown. A [To.Tab] is switched to instead. */
    fun to(place: To)

    fun back()

    /** Leaves what is shown for [place], so that the way back skips it. */
    fun instead(place: To)
}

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

    /** Opens a screen of the phone's own settings, such as `Settings.ACTION_WIFI_SETTINGS`. */
    fun phoneSettings(action: String): Boolean

    /** Hands [text] to another app of the reader's choice. */
    fun share(text: String)

    /** Has another app on the phone translate [text]. False when there is none that can. */
    fun translate(text: String): Boolean

    /** Asks for a permission of Android's. */
    suspend fun allow(permission: String): Boolean
}

/** A file chosen outside the app: [address] is what `ContentResolver` opens. */
data class PickedFile(val address: String, val name: String)

val LocalOutside = staticCompositionLocalOf<Outside> { error("No Outside given") }
