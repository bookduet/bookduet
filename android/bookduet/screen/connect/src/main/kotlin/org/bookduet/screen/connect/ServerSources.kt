package org.bookduet.screen.connect

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.SourceChange

/**
 * Where our server gets scores and shops from, as the reader has them. A change shows at once on every screen, and
 * goes back when the server doesn't take it.
 */
@SingleIn(AppScope::class)
@Inject
class ServerSources(private val advice: Advice, private val scope: CoroutineScope) {

    sealed interface View {
        data object Asking : View
        data object NoServer : View
        data object NoAnswer : View
        data class Known(val all: List<InfoSource>) : View
    }

    /** What the server took, and what it is still to be asked for. */
    private data class Changes(val taken: SourceChange? = null, val waiting: List<SourceChange> = emptyList()) {
        val shown = waiting.fold(taken) { before, next -> before.and(next) }
    }

    private val changes = MutableStateFlow<Map<String, Changes>>(emptyMap())

    /** One change of a source after the other: the server must have the last one last. */
    private val turns = ConcurrentHashMap<String, Mutex>()
    private val times = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val now: Flow<View> = combine(advice.there, times) { there, _ -> there }
        .flatMapLatest { there -> if (there) ask() else flowOf(View.NoServer) }
        .combine(changes) { view, changes ->
            if (view is View.Known) View.Known(view.all.map { it.with(changes[it.id]?.shown) }) else view
        }

    private fun ask(): Flow<View> = flow {
        emit(View.Asking)
        val before = changes.value.mapValues { it.value.taken }
        var answered = false
        advice.sources().collect { told ->
            answered = true
            // It has those that it took before it was asked.
            if (!told.old) changes.update { now ->
                now.mapValues { (id, change) -> if (before[id] == change.taken) change.copy(taken = null) else change }
            }
            emit(View.Known(told.what.sources))
        }
        if (!answered) emit(View.NoAnswer)
    }

    fun again() = times.update { it + 1 }

    /** False when the server didn't take it. It goes on when the screen is left meanwhile. */
    suspend fun change(source: String, change: SourceChange): Boolean =
        // From where it is called, so that two of them come in the order the reader made them in.
        scope.async(start = CoroutineStart.UNDISPATCHED) {
            of(source) { it.copy(waiting = it.waiting + change) }
            turns.computeIfAbsent(source) { Mutex() }.withLock {
                val taken = advice.change(source, change)
                of(source) { Changes(if (taken) it.taken.and(change) else it.taken, it.waiting - change) }
                taken
            }
        }.await()

    private fun of(source: String, change: (Changes) -> Changes) =
        changes.update { it + (source to change(it[source] ?: Changes())) }

    private fun InfoSource.with(change: SourceChange?) =
        copy(
            on = change?.on ?: on,
            signedIn = change?.token?.isNotEmpty() ?: signedIn,
            lists = change?.lists ?: lists
        )
}

private fun SourceChange?.and(new: SourceChange) = SourceChange(
    new.on ?: this?.on,
    new.country ?: this?.country,
    new.token ?: this?.token,
    new.lists ?: this?.lists
)

/** Whether it is asked: one that needs a key of the reader's is only on once it has it. */
internal val InfoSource.works get() = on && (!needsLogin || signedIn)
