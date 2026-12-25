package org.bookduet.sources

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.bookduet.store.Connected
import org.bookduet.store.Setting
import org.bookduet.store.SettingRows

/** The kinds that are there without the reader adding them, and which of them the reader has on. */
@SingleIn(AppScope::class)
@Inject
class FreeLibraries(kinds: Set<SourceKind>, private val settings: SettingRows, private val context: Context) {
    data class Library(val kind: SourceKind, val on: Boolean)

    private val kinds = kinds.filter { it.builtIn }.sortedBy { it.shown.place }

    val all: Flow<List<Library>> = if (this.kinds.isEmpty()) flowOf(emptyList()) else {
        settings.all().map { rows ->
            val chosen = rows.associate { it.name to it.value.toBooleanStrictOrNull() }
            this.kinds.map { Library(it, chosen[nameOf(it.id)] ?: it.onAtFirst) }
        }.distinctUntilChanged()
    }

    /** Those that are on, as if they were connected. */
    internal val connected = all.map { all -> all.filter { it.on }.map { asConnected(it.kind) } }

    /** Books that were added from one that is turned off stay, and open. */
    suspend fun turn(id: String, on: Boolean) = settings.put(Setting(nameOf(id), "$on"))

    internal fun one(id: String): Connected? = kinds.find { it.id == id }?.let(::asConnected)

    private fun asConnected(kind: SourceKind) =
        Connected(kind.id, kind.id, context.getString(kind.shown.name), addedAt = 0)

    private fun nameOf(id: String) = "free.$id"
}
