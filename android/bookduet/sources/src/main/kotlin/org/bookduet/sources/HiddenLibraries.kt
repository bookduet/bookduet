package org.bookduet.sources

import org.bookduet.store.Connected
import org.bookduet.store.Connections

/** The [Libraries] of a server that [ask] lists. Those the reader hid are remembered with the connection. */
class HiddenLibraries(
    private val connected: Connected,
    private val connections: Connections,
    private val ask: suspend () -> List<Libraries.Library>
) : Libraries {
    @Volatile private var hidden = connected.options?.lines().orEmpty().toSet()

    override suspend fun all() = ask().map { it.copy(shown = it.id !in hidden) }

    override suspend fun show(ids: Set<String>) {
        hidden = ask().map { it.id }.toSet() - ids
        connections.setOptions(connected.id, hidden.joinToString("\n").ifEmpty { null })
    }

    suspend fun shown() = all().filter { it.shown }
}
