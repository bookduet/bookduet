package org.bookduet.screen.book

import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.FreeBook
import org.bookduet.library.FreeBooks
import org.bookduet.library.toHear
import org.bookduet.library.toRead
import org.bookduet.sources.Saver
import org.bookduet.store.Books
import org.bookduet.store.Copy
import org.bookduet.store.SavingState
import org.bookduet.store.Savings

/** Gets free books: they are the reader's from then on, and are saved like every other book. */
@Inject
class Getting(
    private val free: FreeBooks,
    private val books: Books,
    private val savings: Savings,
    private val saver: Saver
) {
    /** It goes on when the reader leaves the screen. */
    suspend fun get(one: FreeBook): Copy? = withContext(NonCancellable) {
        val copies = free.add(listOf(one))
        (copies.toRead ?: copies.toHear)?.also { saver.save(listOf(it)) }
    }

    /**
     * The same, and waits for the file. Null when it can't be had. When the phone may not fetch it now, such as
     * without Wi-Fi, the book can be opened all the same: the reader's page then gets it for this once.
     */
    suspend fun untilHere(one: FreeBook, onPart: (Double?) -> Unit): Long? {
        val copy = get(one) ?: return null
        val ways = combine(books.copiesNow(copy.work), savings.all()) { copies, savings ->
            val saving = savings.find { it.copy == copy.id }
            when {
                copies.any { it.id == copy.id && it.saved != null } -> Way.Here
                // It leaves the list of those on their way a moment before or after it is here.
                saving == null -> if (books.copy(copy.id)?.saved != null) Way.Here else Way.Lost
                saving.state == SavingState.Failed -> Way.Lost
                saving.state == SavingState.Waiting -> Way.Waits
                else -> Way.Comes(saving.of?.takeIf { it > 0 }?.let { saving.bytes.toDouble() / it })
            }
        }
        withTimeoutOrNull(LongestWait) { ways.first { it != Way.Waits } } ?: return copy.work
        // It waits again when the connection is lost on the way.
        val end = ways.onEach { if (it is Way.Comes) onPart(it.fraction) }.first { it !is Way.Comes }
        return copy.work.takeIf { end == Way.Here }
    }

    /** Lets [all] be looked at and heard before the reader takes one. Null when there is nothing. */
    suspend fun look(all: List<FreeBook>): Long? = free.add(all).firstOrNull()?.work

    suspend fun leave(all: List<FreeBook>) = free.leave(all)

    private sealed interface Way {
        data object Waits : Way
        data class Comes(val fraction: Double?) : Way
        data object Here : Way
        data object Lost : Way
    }

    private companion object {
        val LongestWait = 2.seconds
    }
}
