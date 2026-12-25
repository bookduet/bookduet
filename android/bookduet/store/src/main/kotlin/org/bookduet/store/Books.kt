package org.bookduet.store

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

/** A book a source has. [key] is what the source calls it, whatever the number of [files]. */
data class FoundBook(
    val key: String,
    val title: String,
    val author: String,
    val files: List<FoundFile>,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
)

data class FoundFile(val format: String, val bytes: Long? = null)

@Dao
@Suppress("TooManyFunctions") // One function per question to the database.
abstract class Books {

    /**
     * Adds the books and files of [source] that aren't stored yet, each book as a work of its own. One without a
     * file is left out: there is nothing to open.
     */
    @Transaction
    open suspend fun add(source: String, found: List<FoundBook>, now: Long) {
        val books = found.filter { it.files.isNotEmpty() }.distinctBy { it.key }
        val stored = books.map { it.key }.chunked(MaxVariables).flatMap { copiesOf(source, it) }.groupBy { it.key }
        val new = books.filter { it.key !in stored }
        val works = insertWorks(
            new.map { Work(0, it.title, it.author, it.series, it.seriesNumber, it.language, now) },
        )
        insertWords(
            new.zip(works) { book, work ->
                Words(work, wordsOf(listOfNotNull(book.title, book.author, book.series).joinToString(" ")))
            },
        )
        val workOf = new.map { it.key }.zip(works).toMap() + stored.mapValues { (_, copies) -> copies.first().work }
        insertCopies(
            books.flatMap { book ->
                val formats = stored[book.key].orEmpty().map { it.format }
                book.files.distinctBy { it.format }.filter { it.format !in formats }
                    .map { Copy(0, workOf.getValue(book.key), source, book.key, it.format, it.bytes) }
            },
        )
    }

    /** Forgets a source and the works nothing else has. */
    @Transaction
    open suspend fun removeSource(source: String) {
        deleteCopies(source)
        deleteWordsWithoutCopies()
        deleteWorksWithoutCopies()
    }

    /** The books with a word starting with each word of [text]; those whose title starts with [text] first. */
    suspend fun search(text: String, limit: Int = 50): List<Work> {
        val start = plainText(text)
        return matchOf(text)?.let { match(it, start, "$start\uFFFF", limit) }.orEmpty()
    }

    @Query(ByTitle)
    abstract fun byTitle(): PagingSource<Int, Work>

    @Query(ByAuthor)
    abstract fun byAuthor(): PagingSource<Int, Work>

    @Query(ByAdded)
    abstract fun byAdded(): PagingSource<Int, Work>

    @Query("SELECT * FROM copies WHERE work = :work")
    abstract suspend fun copies(work: Long): List<Copy>

    @Query("SELECT count(*) FROM works")
    abstract suspend fun count(): Int

    @Insert
    protected abstract suspend fun insertWorks(works: List<Work>): List<Long>

    @Insert
    protected abstract suspend fun insertCopies(copies: List<Copy>)

    @Insert
    internal abstract suspend fun insertWords(words: List<Words>)

    @Query("SELECT * FROM copies WHERE source = :source AND `key` IN (:keys)")
    protected abstract suspend fun copiesOf(source: String, keys: List<String>): List<Copy>

    @Query(Search)
    protected abstract suspend fun match(match: String, start: String, end: String, limit: Int): List<Work>

    @Query("DELETE FROM copies WHERE source = :source")
    protected abstract suspend fun deleteCopies(source: String)

    @Query("DELETE FROM words WHERE rowid NOT IN (SELECT work FROM copies)")
    protected abstract suspend fun deleteWordsWithoutCopies()

    @Query("DELETE FROM works WHERE id NOT IN (SELECT work FROM copies)")
    protected abstract suspend fun deleteWorksWithoutCopies()

    internal companion object {
        /** SQLite takes at most 32,766 in one question. */
        private const val MaxVariables = 10_000

        // Apart, so that a test can ask SQLite whether it answers them from an index.
        const val ByTitle = "SELECT * FROM works ORDER BY sortTitle, id"
        const val ByAuthor = "SELECT * FROM works ORDER BY sortAuthor, sortTitle, id"
        const val ByAdded = "SELECT * FROM works ORDER BY addedAt DESC, id DESC"
        const val Search =
            "SELECT works.* FROM words JOIN works ON works.id = words.rowid WHERE words MATCH :match " +
                "ORDER BY sortTitle >= :start AND sortTitle < :end DESC, sortTitle LIMIT :limit"
    }
}
