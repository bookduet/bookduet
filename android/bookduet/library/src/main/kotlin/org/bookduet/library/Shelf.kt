package org.bookduet.library

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import org.bookduet.store.Copy
import org.bookduet.store.Reading
import org.bookduet.store.Work
import org.bookduet.store.isAudio

/** A book of the reader's own with everything a list or its page says about it. */
data class ShelfBook(val work: Work, val copies: List<Copy>, val reading: Reading?, val score: Score? = null) {
    val hasAudio: Boolean get() = copies.any { it.isAudio }
    val hasText: Boolean get() = copies.any { !it.isAudio }
    val saved: Boolean get() = copies.any { it.saved != null }
    val finished: Boolean get() = reading?.finishedAt != null
    val started: Boolean get() = !finished && (reading?.fraction ?: 0.0) > 0
}

/** Our score out of 5, over [ratings] ratings. */
data class Score(val stars: Double, val ratings: Int)

enum class Order { Opened, Title, Author, Score, Added }

/** What to show of the library. */
data class Shown(
    val order: Order = Order.Opened,
    val text: String = "",
    val saved: Boolean = false,
    val audio: Boolean = false,
    val unread: Boolean = false,
    val finished: Boolean = false,
    val notMyTaste: Boolean = false,
    /** Empty for all of them. */
    val sources: Set<String> = emptySet(),
    val list: Long? = null
)

data class SeriesOnShelf(
    val name: String,
    val author: String,
    /** The picture of its first book. */
    val cover: String?,
    val read: Int,
    val yours: Int
)

data class AuthorOnShelf(val name: String, val books: Int)

/** The reader's own books, from every source, each once. */
interface Shelf {
    fun books(shown: Shown): Flow<PagingData<ShelfBook>>

    fun count(shown: Shown): Flow<Int>

    fun series(text: String): Flow<PagingData<SeriesOnShelf>>

    fun authors(text: String): Flow<PagingData<AuthorOnShelf>>

    /** The books of one series, in order. */
    fun inSeries(name: String, author: String): Flow<List<ShelfBook>>

    fun byAuthor(name: String): Flow<List<ShelfBook>>

    fun book(work: Long): Flow<ShelfBook?>

    suspend fun search(text: String, limit: Int = 50): List<ShelfBook>

    /** What was opened last and isn't finished. */
    fun lastOpened(): Flow<ShelfBook?>
}

/** What the reader says about a book. Each returns what undoes it. */
interface Opinions {
    suspend fun finish(works: List<Long>): Undo

    suspend fun notMyTaste(works: List<Long>, not: Boolean = true): Undo

    suspend fun rate(work: Long, stars: Int?, narrator: Boolean = false): Undo
}

fun interface Undo {
    suspend fun undo()
}
