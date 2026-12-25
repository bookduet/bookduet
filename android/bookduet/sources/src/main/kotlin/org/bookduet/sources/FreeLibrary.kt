package org.bookduet.sources

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook

/**
 * A library on the web that is free for everyone. The app has it from the start, and the reader only turns it on or
 * off: see [FreeLibraries]. It is a kind and its one source at once, because there is nothing to connect.
 */
abstract class FreeLibrary(
    final override val id: String,
    @StringRes name: Int,
    @StringRes about: Int,
    @DrawableRes icon: Int,
    place: Int
) : SourceKind,
    Source,
    Catalogue {
    final override val shown = SourceKind.Shown(name, about, icon, SourceKind.Group.Free, place)
    final override val signIn = null
    final override val builtIn = true
    override val onAtFirst = true

    /** The site its covers are on, with all below it. */
    protected abstract val picturesAt: String
    final override val catalogue: Catalogue get() = this

    final override suspend fun connect(answers: SourceKind.Answers) = SourceKind.Connection(id, null, null)

    final override fun open(connected: Connected, secrets: Map<String, String>): Source = this

    /** These sites want to know who asks for a picture, too. */
    final override suspend fun cover(address: String): Opened? = address.toHttpUrlOrNull()
        ?.takeIf { it.host == picturesAt || it.host.endsWith(".$picturesAt") }?.let { Opened.There(it, AskerHeaders) }

    /** Nothing by itself: a book is added when the reader wants it. */
    final override fun books(): Flow<List<FoundBook>> = emptyFlow()

    companion object {
        /** Who asks. These sites let a program in when it says what it is and where its makers can be found. */
        const val AppName = "BookDuet (+https://github.com/bookduet/bookduet)"

        /** For its [Web]. */
        val Asker: Login = KeyLogin("User-Agent", AppName)

        /** For what it says is [Opened.There]. */
        val AskerHeaders: Headers = headersOf("User-Agent", AppName)
    }
}
