package org.bookduet.library.sync

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.library.AtStart
import org.bookduet.library.Progress
import org.bookduet.library.Settings
import org.bookduet.sources.ByName
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Books
import org.bookduet.store.Exchanges
import org.bookduet.store.Nexts
import org.bookduet.store.Place

/** What the exchange with the reader's servers works with. */
@Inject
class SyncParts(
    val sources: Sources,
    val byName: ByName,
    val clocks: ServerClocks,
    val phone: ThisPhone,
    val books: Books,
    val nexts: Nexts,
    val answers: Answers,
    val exchanges: Exchanges
)

/** What more there is than single books to keep the same here and on a server. Each adds itself to the app's set. */
fun interface AlsoSynced {
    /** False when a server is there and didn't answer: then it is tried again. */
    suspend fun sync(): Boolean
}

/** What came of asking about a book. */
enum class Checked { Answered, NoAnswer, NoServer }

/**
 * Keeps the reader's devices together: their places, notes, finished books and reading time go to every server that
 * keeps them, and what the other devices did comes back. The database is the truth of this phone. What a server
 * couldn't be told waits there, and is sent when there is a connection, however often the app was closed in between.
 *
 * It never moves the reader: a place of another device is only written down beside this phone's own.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class Syncing(
    private val parts: SyncParts,
    private val progress: Progress,
    settings: Settings,
    private val later: Later,
    private val also: Set<@JvmSuppressWildcards AlsoSynced>,
    private val clock: Clock,
    private val scope: CoroutineScope
) : AtStart {
    private val servers = Servers(parts, settings)

    /** One work at a time: two at once would send the same thing twice. */
    private val one = Mutex()

    /** Follows the reader: what they have closed, paused or finished goes to the servers at once. */
    override fun start() {
        scope.launch { progress.rested.collect { check(it) } }
        // Fewer are left when some were told, and as many when a server is away: then it isn't asked again and again.
        scope.launch {
            parts.exchanges.finishesSaid().distinctUntilChanged().filter { it > 0 }.collect {
                // A whole library can be ticked at once: a server that is away isn't asked about each of its books.
                if (finishes().any { exchange(it).missed }) later.plan()
            }
        }
    }

    /** The books of which a server may not know that they are finished, or aren't any more. */
    private suspend fun finishes(): List<Long> {
        val all = parts.exchanges.allFinishesSaid()
        val one = all.firstOrNull() ?: return all
        // Our own server knows every book, the others only theirs.
        val ours = answer { servers.ours(one) }
        return if (ours != null) all else parts.exchanges.finishesSaid(servers.keepers())
    }

    /** The app has come to the front. */
    fun opened() {
        scope.launch { if (!all(Recent)) later.plan() }
    }

    /**
     * Sends whatever waits, and asks about the books the reader is in, unless that was done less than [since] ago.
     * False when a server didn't answer.
     */
    suspend fun all(since: Long = 0): Boolean {
        val waiting = parts.exchanges.waiting() + finishes()
        val recent = parts.nexts.lastRead(Lately).first().map { it.id }
            .filter { clock.millis() - (checkedAt(it).first() ?: 0) >= since }
        val books = (waiting + recent).distinct().map { exchange(it) }
        return also.map { it.sync() }.all { it } && books.none { it.missed }
    }

    /** Checks the books the reader is in, and those they just finished. */
    suspend fun checkLastRead() = parts.nexts.lastRead(Lately).first().forEach { check(it.id) }

    /** When a server last answered about [work]. */
    fun checkedAt(work: Long): Flow<Long?> = parts.answers.to(question(work)).map { it?.at }

    /** Tells the servers about [work] and asks them. */
    suspend fun check(work: Long): Checked {
        val outcome = exchange(work)
        if (outcome.missed) later.plan()
        return when {
            outcome.answered -> Checked.Answered
            outcome.missed -> Checked.NoAnswer
            else -> Checked.NoServer
        }
    }

    /** [missed] means that a server is there which didn't answer. */
    private class Outcome(val answered: Boolean, val missed: Boolean)

    private suspend fun exchange(work: Long): Outcome = one.withLock {
        val rows = parts.exchanges
        val places = rows.places(work).filter { it.device == Place.ThisDevice }
        val finishSaid = rows.reading(work)?.finishSaidAt
        val marks = rows.marks(work)
        val sittings = rows.sittings(work).filterNot { progress.isOpen(it.id) }
        val told = askAll(work) { server ->
            Exchange(work, server, parts.phone, rows, clock).run(sittings)
        }
        if (told.any { it == Told.All || it == Told.Part }) {
            parts.answers.put(Answer(question(work), "", clock.millis()))
        }
        if (told.isNotEmpty() && told.all { it == Told.All }) {
            // Only as they were when this began.
            places.filterNot { it.sent }.forEach { rows.replace(it, it.copy(sent = true)) }
            finishSaid?.let { rows.finishTold(work, it) }
            marks.filterNot { it.sent }.forEach { rows.replace(it, it.copy(sent = true)) }
            sittings.forEach {
                rows.sent(it.id, it.endedAt)
                rows.forget(it.id)
            }
        }
        Outcome(told.any { it == Told.All || it == Told.Part }, Told.Nothing in told)
    }

    /** What a server has been told: [Part] when it refused something, [Nothing] when it didn't answer. */
    private enum class Told { All, Part, Nothing }

    /** Our own server first: it knows the names of the devices. */
    private suspend fun askAll(work: Long, ask: suspend (Server) -> Boolean): List<Told> =
        listOf(suspend { listOfNotNull(servers.ours(work)) }, suspend { servers.sources(work) }).flatMap { find ->
            val found = answer { find() }
            if (found == null) listOf(Told.Nothing) else found.mapNotNull { server ->
                try {
                    if (ask(server)) Told.All else Told.Part
                } catch (_: SourceProblem.NotFound) {
                    // It doesn't have the book any more, or isn't new enough to keep places.
                    null
                } catch (_: SourceProblem) {
                    Told.Nothing
                }
            }
        }

    private suspend fun <T> answer(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: SourceProblem) {
        null
    }

    companion object {
        /** Under which the database keeps when a server last answered about [work]. */
        fun question(work: Long) = "devices?$work"

        private const val Lately = 5

        /** Android's own screens, too, send the app away and back. */
        private const val Recent = 60_000L
    }
}
