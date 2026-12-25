package org.bookduet.sources

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.store.Books
import org.bookduet.store.Connected
import org.bookduet.store.Connections

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ConnectedSources(
    override val kinds: Set<SourceKind>,
    private val connections: Connections,
    private val books: Books,
    private val secrets: Secrets,
    private val clock: Clock
) : Sources {
    private val open = ConcurrentHashMap<String, Source>()

    /** One check of a source waits for the other: what one of them drops, the other may just have added. */
    private val turns = ConcurrentHashMap<String, Mutex>()

    private val lastAsked = ConcurrentHashMap<String, Long>()

    override val connected: Flow<List<Connected>> = connections.all()

    override val checking = MutableStateFlow(emptySet<String>())

    override suspend fun source(id: String): Source? {
        val connected = connections.all().first().find { it.id == id } ?: return null
        val kind = kinds.find { it.id == connected.kind } ?: return null
        return open[id] ?: kind.open(connected, secrets.of(id)).also { open[id] = it }
    }

    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?): Connected {
        val connection = try {
            kind(kind).connect(answers)
        } catch (problem: SourceProblem.OtherServer) {
            // It answered, but not as this kind does. Another kind may know it.
            val other = problem.kind ?: kinds.find { it.id != kind && it.isAt(answers.address) }?.id
            throw SourceProblem.OtherServer(other, problem)
        }
        val before = connections.all().first().find { it.id == change }
        val id = change ?: UUID.randomUUID().toString()
        secrets.keep(id, connection.secrets)
        open -= id
        val connected = Connected(
            id,
            kind,
            connection.name,
            connection.address,
            connection.user,
            connection.options,
            addedAt = before?.addedAt ?: clock.millis()
        )
        connections.put(connected)
        return connected
    }

    override suspend fun check(id: String?) = coroutineScope {
        connections.all().first().filter { id == null || it.id == id }.map { async { check(it) } }.awaitAll()
        Unit
    }

    private suspend fun check(connected: Connected) {
        val id = connected.id
        turns.computeIfAbsent(id) { Mutex() }.withLock {
            checking.update { it + id }
            try {
                val problem = problemOf(connected)
                connections.setChecked(id, clock.millis(), problem?.message)
            } finally {
                checking.update { it - id }
            }
        }
    }

    /** Asks for everything [connected] has. Returns what went wrong, if something did. */
    private suspend fun problemOf(connected: Connected): SourceProblem? = try {
        val id = connected.id
        source(id)?.let { source ->
            // Later than the check before, even when that was in the same millisecond.
            val since = maxOf(clock.millis(), (lastAsked[id] ?: 0) + 1).also { lastAsked[id] = it }
            source.books().takeWhile { isThere(id) }.collect { books.add(id, it, since) }
            // Removed while it was asked: what came after that goes too.
            books.dropUnseen(id, if (isThere(id)) since else Long.MAX_VALUE, keepSaved = isElsewhere(connected.kind))
            val refused = source.refused()
            connections.refuseOnly(id, if (isThere(id)) refused else emptyList())
        }
        null
    } catch (problem: SourceProblem) {
        problem
    }

    private suspend fun isThere(id: String) = connections.all().first().any { it.id == id }

    override suspend fun remove(id: String) {
        val kind = connections.all().first().find { it.id == id }?.kind
        connections.delete(id)
        connections.forgetRefused(id)
        secrets.forget(id)
        open -= id
        books.removeSource(id, keepSaved = kind?.let(::isElsewhere) ?: true)
    }

    /** What was downloaded is the reader's to keep. A file in one of their folders is only listed here. */
    private fun isElsewhere(kind: String) = kinds.find { it.id == kind }?.shown?.group != SourceKind.Group.Phone
}
