package org.bookduet.library.history

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.library.AtStart
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Books
import org.bookduet.store.Readings

/** Hears that the reader gave a book stars, or took them back. */
fun interface HearsRatings {
    suspend fun rated(work: Long)
}

/**
 * Sends the reader's stars to the services they chose for it, from then on. What can't be sent now waits, by the
 * number of its book, for the next rating or the next start of the app, unless the reader wants nothing sent any more.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<HearsRatings>())
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@Inject
class SendsRatings(
    formats: Set<HistoryFormat>,
    private val login: AccountLogin,
    private val settings: Settings,
    private val books: Books,
    private val readings: Readings,
    private val scope: CoroutineScope
) : HearsRatings, AtStart {
    private val services = formats.filter { it.account != null }
    private val one = Mutex()

    override suspend fun rated(work: Long) {
        val chosen = services.filter { settings.of(wanted(it)).first() }.ifEmpty { return }
        one.withLock { chosen.forEach { wait(it, waiting(it) + work) } }
        start()
    }

    override fun start() {
        scope.launch { services.forEach { send(it) } }
    }

    private suspend fun send(service: HistoryFormat) = one.withLock {
        val account = checkNotNull(service.account)
        try {
            for (work in waiting(service)) {
                if (!settings.of(wanted(service)).first()) return@withLock wait(service, emptySet())
                val book = ratedBook(work)
                try {
                    // False is an answer too: the service doesn't have the book.
                    if (book != null) account.rate(login.token(account), book)
                    wait(service, waiting(service) - work)
                } catch (_: SourceProblem.Broken) {
                    // This one waits, and the next may go.
                }
            }
        } catch (_: SourceProblem) {
            // No network, or signed out: they all wait.
        }
    }

    private suspend fun ratedBook(work: Long): RatedBook? {
        val book = books.work(work).first() ?: return null
        val reading = readings.of(work).first()
        return RatedBook(book.title, book.author, book.isbn, reading?.finishedAt != null, reading?.stars)
    }

    private suspend fun waiting(service: HistoryFormat): Set<Long> =
        settings.of(waitingFor(service)).first().split(' ').mapNotNull { it.toLongOrNull() }.toSet()

    private suspend fun wait(service: HistoryFormat, works: Set<Long>) =
        settings.set(waitingFor(service), works.joinToString(" "))

    /** On another phone the books have other numbers. */
    private fun waitingFor(service: HistoryFormat) = choice("${Choices.OnThisPhone}ratings.${service.id}.waiting", "")

    companion object {
        /** Whether the reader wants their stars sent to [service]. */
        fun wanted(service: HistoryFormat): Choice<Boolean> = choice("ratings.${service.id}", false)
    }
}
