package org.bookduet.ratings

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.server.BookName
import org.bookduet.server.short
import org.bookduet.store.Books
import org.bookduet.store.NewScore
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
            var before: AskedBy? = null
            ratings.by.collectLatest { by ->
                // Another server knows other scores.
                if (before != null) settings.set(Way, Way.atFirst)
                before = by
                while (by == AskedBy.Server) {
                    fetch()
                    delay(LookEvery)
                }
            }
        }
    }

    /** Goes on where it was stopped, as a large library takes minutes, and with the books that came since. */
    internal suspend fun fetch() {
        val last = settings.of(Way).first()
        var at = if (last.finishedAt > 0 && clock.millis() - last.finishedAt > FreshFor) Way.atFirst else last
        val found = mutableListOf<NewScore>()
        var parts = 0
        do {
            val part = books.names(at.after, PartSize)
            val new = newOf(part)
            val goesOn = new != null && part.size == PartSize
            found += new.orEmpty()
            if (new != null) at = at.past(part, isAll = !goesOn)
            // Many at once, as every screen with books on it then reads them again.
            if (!goesOn || ++parts % PartsAtOnce == 0) {
                books.setNewScores(found)
                settings.set(Way, at)
                found.clear()
            }
            if (goesOn) delay(Pause)
        } while (goesOn)
    }

    private fun Way.past(part: List<WorkName>, isAll: Boolean) = Way(
        part.lastOrNull()?.id ?: after,
        if (isAll && finishedAt == 0L) clock.millis() else finishedAt
    )

    /** Only what changed. That there is no score says nothing: the server may not have asked yet. */
    private suspend fun newOf(part: List<WorkName>): List<NewScore>? {
        if (part.isEmpty()) return emptyList()
        val names = part.map { BookName(it.title, it.author, it.isbn, it.language).short() }
        return ratings.scores(names, look = false)?.scores?.zip(part)?.mapNotNull { (score, work) ->
            score?.takeIf { it.score != work.score || it.ratings != work.ratings }
                ?.let { NewScore(work, it.score, it.ratings) }
        }
    }

    /** The last book that was asked about, and when all had been: 0 while there are some left. */
    internal data class Way(val after: Long, val finishedAt: Long)

    internal companion object {
        const val PartSize = 500
        private const val PartsAtOnce = 10
        private val Pause = 1.seconds
        private val FreshFor = 1.days.inWholeMilliseconds
        private val LookEvery = 5.minutes
        val Way = Choice(
            "${Choices.OnThisPhone}ratings.library",
            Way(0, 0),
            { "${it.after} ${it.finishedAt}" }
        ) { text ->
            text.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }?.let { Way(it[0], it[1]) }
        }
    }
}
