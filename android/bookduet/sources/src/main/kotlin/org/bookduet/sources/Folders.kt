package org.bookduet.sources

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A source made of folders on this phone, which the reader picks. What changes shows after the next check. */
interface Folders {
    /** [there] is false while Android can't show it, such as one on a card that was taken out. */
    data class Folder(val address: String, val name: String, val there: Boolean = true)

    fun all(): Flow<List<Folder>>

    suspend fun add(address: String)

    suspend fun remove(address: String)
}

/** Looks what came to the reader's folders while the app was away. */
@SingleIn(AppScope::class)
@Inject
class FolderWatch(private val sources: Sources, private val clock: Clock, private val scope: CoroutineScope) {

    fun look() = scope.launch {
        val before = clock.millis() - Fresh.inWholeMilliseconds
        val phone = sources.kinds.filter { it.shown.group == SourceKind.Group.Phone }.map { it.id }
        sources.connected.first().filter { it.kind in phone && (it.checkedAt ?: 0) < before }
            .filter { sources.source(it.id)?.folders?.all()?.first().orEmpty().isNotEmpty() }
            .forEach { sources.check(it.id) }
    }

    private companion object {
        /** Android's own folder picker, too, sends the app away and back. */
        val Fresh = 1.minutes
    }
}
