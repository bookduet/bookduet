package org.bookduet.screen.connect

import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.server.Advice
import org.bookduet.server.Library

/** Whether our server looks up the ratings of all its books ahead, and how far it is. Only its owner can say so. */
@Inject
class WholeLibrary(private val advice: Advice, private val scope: CoroutineScope) {
    /** What the reader chose here, until the server says the same or doesn't take it. */
    private val chosen = MutableStateFlow<Boolean?>(null)

    /** The server must have the last choice last. */
    private val turn = Mutex()
    private val taken = Channel<Unit>(Channel.CONFLATED)

    /** Null while nobody can tell. The server is asked again now and then while somebody looks. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val now: Flow<Library?> = advice.there.flatMapLatest { if (it) ask() else flowOf(null) }
        .combine(chosen) { library, chosen -> library?.copy(on = chosen ?: library.on) }

    private fun ask(): Flow<Library?> = flow {
        emit(null)
        while (true) {
            advice.library()?.let {
                emit(it)
                chosen.compareAndSet(it.on, null)
            }
            withTimeoutOrNull(LookEvery) { taken.receive() }
        }
    }

    /** False when the server didn't take it. It goes on when the screen is left meanwhile. */
    suspend fun rate(on: Boolean): Boolean = scope.async(start = CoroutineStart.UNDISPATCHED) {
        chosen.value = on
        turn.withLock { advice.rateLibrary(on) }.also { isTaken ->
            if (isTaken) taken.send(Unit) else chosen.compareAndSet(on, null)
        }
    }.await()

    private companion object {
        val LookEvery = 30.seconds
    }
}
