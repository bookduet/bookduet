package org.bookduet.screen.taste

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEmpty
import org.bookduet.library.Country
import org.bookduet.server.Advice
import org.bookduet.server.BestAsked
import org.bookduet.server.KnownBook
import org.bookduet.store.Books
import org.bookduet.store.Other
import org.bookduet.store.PastBooks
import org.bookduet.store.Work
import org.bookduet.store.named
import org.bookduet.store.plainText
import org.bookduet.store.samenessOf

/** A book to choose: the reader's own, one the server knows, or both. */
data class BookToPick(
    val title: String,
    val author: String,
    val cover: String?,
    val work: Long? = null,
    val other: Other? = null
) {
    val same: String get() = samenessOf(title, author) ?: plainText(title)
}

/** Finds books by name, the reader's own first, then those our server knows. */
@Inject
class PickBook(
    private val own: Books,
    private val past: PastBooks,
    private val advice: Advice,
    private val country: Country
) {
    fun find(text: String): Flow<List<BookToPick>> = flow {
        if (text.isBlank()) return@flow emit(emptyList())
        val known = advice.search(text, country.now.first(), Country.languages()).map { it.what.books }
        emitAll(joined(own.search(text, Most), known))
    }

    /** What to offer before anything is typed: the reader's own, then what most readers love. */
    fun wellKnown(): Flow<List<BookToPick>> = flow {
        val known = advice.best(BestAsked(languages = Country.languages())).map { it.what.books }
        emitAll(joined(past.wellKnown(Most), known))
    }

    suspend fun of(work: Long?, key: String?): BookToPick? {
        val other = key?.let { past.known(it) }
        val mine = work?.let { own.work(it).first() }
        return mine?.toPick()?.copy(other = other)
            ?: other?.let { BookToPick(it.title, it.author, it.cover, other = it) }
    }

    /** The reader's own don't wait for the server. That there are none is known only when it has answered. */
    private fun joined(mine: List<Work>, known: Flow<List<KnownBook>>): Flow<List<BookToPick>> = flow {
        if (mine.isNotEmpty()) emit(joined(mine, emptyList()))
        emitAll(known.map { joined(mine, it) }.onEmpty { emit(joined(mine, emptyList())) })
    }

    private fun joined(mine: List<Work>, known: List<KnownBook>): List<BookToPick> {
        val others = known.map { BookToPick(it.title, it.author, it.cover, other = it.toOther()) }
            .groupBy { book ->
                (mine.named(book.title, book.author) ?: mine.find { it.toPick().same == book.same })?.id
            }
        val own = mine.map { it.toPick().copy(other = others[it.id]?.first()?.other) }
        return (own + others[null].orEmpty()).distinctBy { it.same }.take(Most)
    }

    private fun Work.toPick() = BookToPick(title, author, cover, work = id)

    private companion object {
        const val Most = 30
    }
}

/** What [find] gives for [text], once the reader stops typing. Null until then. */
@Composable
internal fun foundBooks(text: String, find: (String) -> Flow<List<BookToPick>>): List<BookToPick>? {
    val found by produceState<List<BookToPick>?>(null, text) {
        if (text.isNotBlank()) delay(TypingMillis)
        find(text).collect { value = it }
    }
    return found
}

internal const val TypingMillis = 300L
