package org.bookduet.sources

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Books
import org.bookduet.store.Connected
import org.bookduet.store.Connections

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // [Sources], and the steps of a check.
class ConnectedSources(
    override val kinds: Set<SourceKind>,
    private val connections: Connections,
    private val free: FreeLibraries,
    private val books: Books,
    private val answers: Answers,
    private val secrets: Secrets,
    private val reach: Reach,
    private val clock: Clock,
    private val scope: CoroutineScope
) : Sources {
    private val checks = ConcurrentHashMap<String, Check>()
    private val open = ConcurrentHashMap<String, Source>()
    private val opening = Mutex()

    private val lastAsked = ConcurrentHashMap<String, Long>()

    override val connected: Flow<List<Connected>> = combine(
        connections.all(),
        free.connected
    ) { all, free -> all + free }

    override val checking = MutableStateFlow(emptySet<String>())

    /** Never two of one: each would renew the login the other one uses. */
    override suspend fun source(id: String): Source? = open[id] ?: opening.withLock {
        open[id]?.let { return it }
        val connected = connections.one(id) ?: free.one(id) ?: return null
        // An older version of the app may not know the kind any more.
        val kind = kinds.find { it.id == connected.kind } ?: return null
        kind.open(connected, secrets.of(id)).also { open[id] = it }
    }

    override suspend fun connect(kind: String, answers: SourceKind.Answers, change: String?): Connected {
        val connection = if (kind(kind).signIn == null) kind(kind).connect(answers) else signIn(kind, answers)
        val before = connections.one(change.orEmpty())
        val id = change ?: UUID.randomUUID().toString()
        secrets.keep(id, connection.secrets + answers.details.asSecrets())
        val connected = Connected(
            id,
            kind,
            answers.name?.trim()?.ifEmpty { null } ?: before?.name ?: connection.name,
            connection.address,
            connection.user,
            connection.options
                ?: before?.takeIf { it.address == connection.address && it.user == connection.user }?.options,
            addedAt = before?.addedAt ?: clock.millis(),
            checkedAt = before?.checkedAt
        )
        val isAnother = before != null && (before.address != connected.address || before.user != connected.user)
        reopening(id) {
            connections.put(connected)
            if (isAnother) connections.tellAnew(id)
        }
        reach.changed()
        scope.launch { check(id) }
        return connected
    }

    private suspend fun signIn(kind: String, answers: SourceKind.Answers): SourceKind.Connection {
        val address = reach.find(answers.address, answers.details, kind(kind))
        return try {
            reach.trying(
                address,
                answers.details,
                kind(kind)
            ) { kind(kind).connect(answers.copy(address = address.toString())) }
        } catch (problem: SourceProblem) {
            throw betterProblem(problem, address, kind, answers.details)
        }
    }

    /** Of a server that answered, but not as [kind] does, another kind may know what it is. */
    private suspend fun betterProblem(
        problem: SourceProblem,
        address: HttpUrl,
        kind: String,
        details: SourceKind.ConnectionDetails
    ): SourceProblem = when (problem) {
        is SourceProblem.OtherServer, is SourceProblem.NotFound ->
            SourceProblem.OtherServer(
                (problem as? SourceProblem.OtherServer)?.kind ?: kindAt(address, details, kind),
                problem
            )
        is SourceProblem.WrongLogin -> {
            val right = reach.trying(address, details, kind(kind)) { kind(kind).isAt(address.toString()) }
            if (right) problem else kindAt(address, details, kind)?.let { SourceProblem.OtherServer(it, problem) }
                ?: problem
        }
        else -> problem
    }

    private suspend fun kindAt(address: HttpUrl, details: SourceKind.ConnectionDetails, not: String) = kinds.find {
        it.id != not && it.signIn != null && reach.trying(
            address,
            details,
            it
        ) { it.isAt("$address") }
    }?.id

    override suspend fun check(id: String?) = coroutineScope {
        connections.all().first().filter { id == null || it.id == id }.map { async { checked(it.id) } }.awaitAll()
        Unit
    }

    /** One check of a source at a time: who asks for another waits for the one that runs. */
    private suspend fun checked(id: String) {
        while (true) {
            // As it is now: who asked before the reader changed it must not bring the old check back.
            val connected = connections.one(id) ?: return
            val running = checks.computeIfAbsent(id) {
                Check(connected.options, scope.async(start = CoroutineStart.LAZY) { check(connected) })
            }
            // One that began before the reader chose other libraries is of no use.
            val current = running.options == connected.options
            if (!current) running.job.cancel()
            try {
                running.job.await()
                if (current) return
            } catch (_: CancellationException) {
                // It was the source that changed or went. Who waits here goes on.
                currentCoroutineContext().ensureActive()
                scope.ensureActive()
            } finally {
                checks.remove(id, running)
            }
        }
    }

    private suspend fun check(connected: Connected) {
        checking.update { it + connected.id }
        val problem = try {
            val source = source(connected.id) ?: return
            read(connected, source)
            null
        } catch (problem: SourceProblem) {
            problem
        } finally {
            checking.update { it - connected.id }
        }
        connections.checked(connected.id, clock.millis(), problem?.message)
    }

    private suspend fun read(connected: Connected, source: Source) {
        // Later than the check before, even when that was in the same millisecond.
        val since = maxOf(clock.millis(), (lastAsked[connected.id] ?: 0) + 1).also { lastAsked[connected.id] = it }
        val question = "checked ${connected.id}"
        val last = answers.to(question).first()?.let { Json.decodeFromString<Checked>(it.body) }
        val now = Checked(connected.address, connected.user, connected.options, source.changes?.state())
        if (now.state != null && now == last) return
        val changed = changed(source, last, now)
        (changed?.books ?: source.books()).collect {
            if (last != null && last.address != now.address) books.letGoOthers(connected.id, it)
            books.add(connected.id, it, maxOf(since, clock.millis()))
        }
        changed?.let { books.seen(connected.id, it.keys, maxOf(since, clock.millis())) }
        // A catalogue doesn't say what it has no longer: only what it was asked for is here.
        if (source.catalogue == null) books.dropUnseen(connected.id, since, keepSaved = isElsewhere(connected.kind))
        connections.refuseOnly(connected.id, source.refused())
        // A new one: only now are its books known to be the same as those of others.
        if (last == null && source.sync != null) connections.tellAll()
        answers.put(Answer(question, Json.encodeToString(now), since))
    }

    /** Null when the source can't tell what is new since the check before, or was asked something else then. */
    private suspend fun changed(source: Source, last: Checked?, now: Checked): Changes.Changed? {
        val before = last?.state?.takeIf { now.copy(state = it) == last }
        return if (now.state == null || before == null) null else source.changes?.since(before)
    }

    /** What was asked at the last check, and the [state] of the source then. It is no answer to another question. */
    @Serializable
    private data class Checked(val address: String?, val user: String?, val options: String?, val state: String?)

    override suspend fun remove(id: String) {
        val kind = connections.one(id)?.kind
        reopening(id) { connections.delete(id) }
        connections.forgetRefused(id)
        secrets.forget(id)
        reach.changed()
        books.removeSource(id, keepSaved = kind?.let(::isElsewhere) ?: true)
    }

    /** What is open of [id] is no good after [change], nor is a check that runs with it. */
    private suspend fun reopening(id: String, change: suspend () -> Unit) {
        opening.withLock {
            // Before too: who sees the change already must not get what was open until then.
            open -= id
            change()
            open -= id
        }
        checks.remove(id)?.job?.cancelAndJoin()
    }

    /** What was downloaded is the reader's to keep. A file in one of their folders is only listed here. */
    private fun isElsewhere(kind: String) = kinds.find { it.id == kind }?.shown?.group != SourceKind.Group.Phone

    private class Check(val options: String?, val job: Deferred<Unit>)
}
