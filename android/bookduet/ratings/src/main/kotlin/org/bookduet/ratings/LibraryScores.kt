package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Choice
import org.bookduet.library.Settings
import org.bookduet.server.BookName
import org.bookduet.server.short
import org.bookduet.store.Books
import org.bookduet.store.Scored
import org.bookduet.store.WorkName

/**
 * Fetches the scores our server already has of all books, every few days. So a list can be sorted by them, and a book
 * has its score before it is ever looked at.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class LibraryScores(
    private val ratings: Ratings,
    private val books: Books,
    private val settings: Settings,
    private val clock: Clock,
    private val scope: CoroutineScope
) : AtStart {
    override fun start() {
        scope.launch(Dispatchers.Default) {
            ratings.by.collectLatest { by ->
                while (by == AskedBy.Server) {
                    fetch()
                    delay(LookEvery)
                }
            }
        }
    }

    /** Goes on where it was stopped: a large library takes minutes. */
    internal suspend fun fetch() {
        var at = settings.of(Way).first()
        if (at.after == 0L && clock.millis() - at.finishedAt < FreshFor) return
        val found = mutableListOf<Scored>()
        var parts = 0
        do {
            val part = books.names(at.after, PartSize)
            found += newOf(part) ?: return
            val isLast = part.size < PartSize
            at = if (isLast) Way(0, clock.millis()) else Way(part.last().id, 0)
            // Many at once, as every screen with books on it then reads them again.
            if (isLast || ++parts % PartsAtOnce == 0) {
                books.setScores(found)
                settings.set(Way, at)
                found.clear()
            }
            if (!isLast) delay(Pause)
        } while (!isLast)
    }

    /** Only what changed. That there is no score says nothing: the server may not have asked yet. */
    private suspend fun newOf(part: List<WorkName>): List<Scored>? {
        val names = part.map { BookName(it.title, it.author, it.isbn, it.language).short() }
        return ratings.scores(names, look = false)?.scores?.zip(part)?.mapNotNull { (score, work) ->
            score?.takeIf { it.score != work.score || it.ratings != work.ratings }
                ?.let { Scored(work.id, it.score, it.ratings) }
        }
    }

    /** The last book that was asked about, and when all had been. */
    internal data class Way(val after: Long, val finishedAt: Long)

    internal companion object {
        const val PartSize = 500
        private const val PartsAtOnce = 10
        private val Pause = 1.seconds
        private val FreshFor = 3.days.inWholeMilliseconds
        private val LookEvery = 6.hours
        val Way = Choice("ratings.library", Way(0, 0), { "${it.after} ${it.finishedAt}" }) { text ->
            text.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }?.let { Way(it[0], it[1]) }
        }
    }
}
