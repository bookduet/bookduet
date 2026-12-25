package org.bookduet.library

import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.sources.Sync
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.Places

/** Asks the reader's servers where their other devices are in a book. What they say is in [Places]. */
@Inject
class OtherDevices(
    private val shelf: Shelf,
    private val sources: Sources,
    private val places: Places,
    private val settings: Settings,
    private val clock: Clock
) {
    /** When a server last answered about [work]. */
    fun checkedAt(work: Long): Flow<Long?> = settings.of(checked(work))

    /** True when there is a server and it answered. */
    suspend fun check(work: Long): Boolean {
        val copies = shelf.book(work).first()?.copies.orEmpty().distinctBy { it.source to it.key }
        val answered = copies.count { copy -> sources.source(copy.source)?.sync?.let { ask(it, work, copy) } ?: false }
        if (answered > 0) settings.set(checked(work), clock.millis())
        return answered > 0
    }

    private suspend fun ask(sync: Sync, work: Long, copy: Copy): Boolean = try {
        sync.places(copy.key).forEach { there ->
            places.put(
                Place(
                    work,
                    there.device,
                    there.kind,
                    there.fraction,
                    there.at.orEmpty(),
                    page = there.page,
                    deviceName = there.name,
                    seenAt = there.seenAt,
                    sent = true
                )
            )
        }
        true
    } catch (_: SourceProblem) {
        false
    }

    companion object {
        fun checked(work: Long) = Choice<Long?>("devices.checked.$work", null, { it.toString() }, String::toLongOrNull)
    }
}
