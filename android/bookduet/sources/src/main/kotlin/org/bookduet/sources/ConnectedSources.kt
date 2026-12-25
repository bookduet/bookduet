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
import kotlinx.coroutines.flow.first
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

    override val connected: Flow<List<Connected>> = connections.all()

    override suspend fun source(id: String): Source? {
        val connected = connections.all().first().find { it.id == id } ?: return null
        // A kind this version doesn't have, as after going back to an older one, is as good as not connected.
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
        val problem = try {
            val source = source(connected.id) ?: return
            val since = clock.millis()
            source.books().collect { books.add(connected.id, it, maxOf(since, clock.millis())) }
            books.dropUnseen(connected.id, since, keepSaved = isElsewhere(connected.kind))
            connections.forgetRefused(connected.id)
            connections.refuse(source.refused())
            null
        } catch (problem: SourceProblem) {
            problem
        }
        connections.put(connected.copy(checkedAt = clock.millis(), problem = problem?.message))
    }

    override suspend fun remove(id: String) {
        val kind = connections.all().first().find { it.id == id }?.kind
        connections.delete(id)
        connections.forgetRefused(id)
        secrets.forget(id)
        open -= id
        books.removeSource(id, keepSaved = kind?.let(::isElsewhere) ?: true)
    }

    /** What was downloaded is the reader's to keep. A file in one of their folders is only listed here. */
    private fun isElsewhere(kind: String) = kind(kind).shown.group != SourceKind.Group.Phone
}
