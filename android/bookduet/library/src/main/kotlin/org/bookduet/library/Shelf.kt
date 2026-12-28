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
    /** Everybody was asked, and nobody rated it. */
    val unrated: Boolean get() = score == null && work.scoredAt != null
    val started: Boolean get() = !finished && (reading?.fraction ?: 0.0) > 0
}

/** Our score out of 5, over [ratings] ratings. */
data class Score(val stars: Double, val ratings: Int)

/** [Score] minds how many rated a book, and [Highest] doesn't: that is only for books that enough people rated. */
enum class Order { Opened, Title, Author, Score, Added, Highest }

/** What to show of the library. */
data class Shown(
    val order: Order = Order.Opened,
    val text: String = "",
    /** Whether what is called just like [text] comes first, whatever the [order]. */
    val closest: Boolean = false,
    val saved: Boolean = false,
    val audio: Boolean = false,
    val unread: Boolean = false,
    val finished: Boolean = false,
    val notMyTaste: Boolean = false,
    /** Empty for all of them. */
    val sources: Set<String> = emptySet(),
    val list: Long? = null,
    /** Only the books of this author. */
    val author: String? = null,
    val genres: Set<String> = emptySet(),
    /** Empty for all of them. A book that doesn't say its own is never left out. */
    val languages: Set<String> = emptySet(),
    /** Only the books with so many ratings. */
    val ratings: IntRange? = null,
    /** Only the books with this score or a higher one, so 0 leaves out those without any. */
    val rated: Double? = null
)

data class SeriesOnShelf(
    val name: String,
    val author: String,
    /** The book that stands for it: the next one to read, or its first when all are read. */
    val face: Work?,
    val read: Int,
    val yours: Int
)

/** [read] is how many of the [books] the reader has finished. */
data class AuthorOnShelf(val name: String, val books: Int, val read: Int = 0)

/** The reader's own books, from every source, each once. */
interface Shelf {
    fun books(shown: Shown): Flow<PagingData<ShelfBook>>

    fun count(shown: Shown): Flow<Int>

    /** Only their numbers, to do something with all of them. */
    suspend fun ids(shown: Shown): List<Long>

    fun series(text: String): Flow<PagingData<SeriesOnShelf>>

    fun authors(text: String): Flow<PagingData<AuthorOnShelf>>

    /** Those the reader has read, the most read first. */
    fun authorsRead(text: String): Flow<List<AuthorOnShelf>>

    /** The books of one series, in order. */
    fun inSeries(name: String, author: String): Flow<List<ShelfBook>>

    fun byAuthor(name: String): Flow<List<ShelfBook>>

    fun book(work: Long): Flow<ShelfBook?>

    suspend fun search(text: String, limit: Int = 50): List<ShelfBook>

    /** What was opened last and isn't finished. [saved] looks only at what is on the phone. */
    fun lastOpened(saved: Boolean = false): Flow<ShelfBook?>
}

/** What the reader says about a book. Each returns what undoes it. */
interface Opinions {
    suspend fun finish(works: List<Long>): Undo

    /** Takes back that [works] are finished, whenever that was said. */
    suspend fun notFinished(works: List<Long>): Undo

    suspend fun notMyTaste(works: List<Long>, not: Boolean = true): Undo

    suspend fun rate(work: Long, stars: Int?, narrator: Boolean = false): Undo
}

fun interface Undo {
    suspend fun undo()
}
