package org.bookduet.screen.connect

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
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

    private data class Change(val what: SourceChange, val taken: Boolean)

    private val changes = MutableStateFlow<Map<String, Change>>(emptyMap())
    private val times = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val now: Flow<View> = combine(advice.there, times) { there, _ -> there }
        .flatMapLatest { there -> if (there) ask() else flowOf(View.NoServer) }
        .combine(changes) { view, changes ->
            if (view is View.Known) View.Known(view.all.map { it.with(changes[it.id]?.what) }) else view
        }

    private fun ask(): Flow<View> = flow {
        emit(View.Asking)
        val before = changes.value.filterValues { it.taken }
        var answered = false
        advice.sources().collect { told ->
            answered = true
            // It has those that it took before it was asked.
            if (!told.old) changes.update { now -> now.filterNot { (id, change) -> before[id] == change } }
            emit(View.Known(told.what.sources))
        }
        if (!answered) emit(View.NoAnswer)
    }

    fun again() = times.update { it + 1 }

    /** False when the server didn't take it. It goes on when the screen is left meanwhile. */
    suspend fun change(source: String, change: SourceChange): Boolean = scope.async {
        val before = changes.value[source]
        val all = before?.what.and(change)
        changes.update { it + (source to Change(all, taken = false)) }
        val taken = advice.change(source, change)
        changes.update { now ->
            when {
                // Another change came meanwhile, and shows.
                now[source]?.what != all -> now
                taken -> now + (source to Change(all, taken = true))
                before == null -> now - source
                else -> now + (source to before)
            }
        }
        taken
    }.await()

    private fun SourceChange?.and(new: SourceChange) =
        SourceChange(new.on ?: this?.on, new.country ?: this?.country, new.token ?: this?.token)

    private fun InfoSource.with(change: SourceChange?) =
        copy(on = change?.on ?: on, signedIn = change?.token?.isNotEmpty() ?: signedIn)
}

/** Whether it is asked: one that needs a key of the reader's is only on once it has it. */
internal val InfoSource.works get() = on && (!needsLogin || signedIn)
