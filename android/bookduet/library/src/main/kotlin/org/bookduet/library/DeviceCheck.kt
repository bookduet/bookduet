package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Books
import org.bookduet.store.Nexts
import org.bookduet.store.Place
import org.bookduet.store.Places

/** Asks the servers where the reader's other devices are in a book. */
@SingleIn(AppScope::class)
@Inject
class DeviceCheck(
    private val sources: Sources,
    private val books: Books,
    private val places: Places,
    private val answers: Answers,
    private val nexts: Nexts,
    private val clock: Clock
) {
    /** When a server last answered about [work]. */
    fun checkedAt(work: Long): Flow<Long?> = answers.to(question(work)).map { it?.at }

    /** Checks the books the reader is in, and those they just finished. */
    suspend fun checkLastRead() = nexts.lastRead(Lately).first().forEach { check(it.id) }

    /** False when no server could be asked, or none answered. */
    suspend fun check(work: Long): Boolean {
        val asked = books.copies(work).distinctBy { it.source to it.key }.mapNotNull { copy ->
            val sync = sources.source(copy.source)?.sync ?: return@mapNotNull null
            try {
                sync.places(copy.key)
            } catch (_: SourceProblem) {
                null
            }
        }
        asked.flatten().filter { it.device != Place.ThisDevice }.forEach {
            places.put(
                Place(work, it.device, it.kind, it.fraction, it.at.orEmpty(), it.page, null, it.name, it.seenAt, true)
            )
        }
        if (asked.isNotEmpty()) answers.put(Answer(question(work), "", clock.millis()))
        return asked.isNotEmpty()
    }

    private fun question(work: Long) = "devices?$work"

    private companion object {
        const val Lately = 5
    }
}
