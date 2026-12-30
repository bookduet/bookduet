package org.bookduet.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/** A book as every phone knows it. The number of its work is only this phone's. */
data class Named(
    val title: String,
    val author: String,
    val isbn: String? = null,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    val year: Int? = null
)

/** What the reader made, asked for in pieces to be copied, and found again by name when the copy comes back. */
@Dao
@Suppress("TooManyFunctions") // Two for each table: to read it, and to put it back.
abstract class Copying {

    /** The books the reader did something with, after the work [after]. */
    @Query(
        "SELECT * FROM works WHERE id > :after AND (id IN (SELECT work FROM readings) OR " +
            "id IN (SELECT work FROM places) OR id IN (SELECT work FROM marks) OR id IN (SELECT work FROM sittings)) " +
            "ORDER BY id LIMIT :limit"
    )
    abstract suspend fun touched(after: Long, limit: Int): List<Work>

    @Query("SELECT * FROM works WHERE id IN (:ids)")
    abstract suspend fun works(ids: List<Long>): List<Work>

    @Query("SELECT * FROM readings WHERE work IN (:works)")
    abstract suspend fun readings(works: List<Long>): List<Reading>

    @Query("SELECT * FROM places WHERE work IN (:works)")
    abstract suspend fun places(works: List<Long>): List<Place>

    /** With the deleted ones, so that a copy doesn't bring back what was thrown away. */
    @Query("SELECT * FROM marks WHERE work IN (:works)")
    abstract suspend fun marks(works: List<Long>): List<Mark>

    @Query("SELECT * FROM sittings WHERE work IN (:works)")
    abstract suspend fun sittings(works: List<Long>): List<Sitting>

    @Query("SELECT * FROM elsewhere WHERE id IN (:ids)")
    abstract suspend fun others(ids: List<Long>): List<Other>

    @Query("SELECT * FROM marks WHERE id IN (:ids)")
    abstract suspend fun marksNamed(ids: List<String>): List<Mark>

    @Query("SELECT * FROM sittings WHERE id IN (:ids)")
    abstract suspend fun sittingsNamed(ids: List<String>): List<Sitting>

    @Query("SELECT * FROM connected")
    abstract suspend fun connected(): List<Connected>

    @Query("SELECT * FROM settings")
    abstract suspend fun settings(): List<Setting>

    @Query("SELECT * FROM shared")
    abstract suspend fun shared(): List<Shared>

    @Query("SELECT * FROM tastes")
    abstract suspend fun tastes(): List<Taste>

    @Query("SELECT * FROM hidden")
    abstract suspend fun hidden(): List<Hidden>

    @Query("SELECT * FROM lists ORDER BY madeAt")
    abstract suspend fun lists(): List<BookList>

    @Query("SELECT * FROM listed WHERE list = :list ORDER BY addedAt")
    abstract suspend fun listed(list: Long): List<Listed>

    @Query("SELECT * FROM imports ORDER BY at")
    abstract suspend fun imports(): List<Import>

    @Query("SELECT * FROM past WHERE import = :import ORDER BY id")
    abstract suspend fun past(import: Long): List<Past>

    @Upsert
    abstract suspend fun putReadings(readings: List<Reading>)

    @Upsert
    abstract suspend fun putPlaces(places: List<Place>)

    @Upsert
    abstract suspend fun putMarks(marks: List<Mark>)

    @Upsert
    abstract suspend fun putSittings(sittings: List<Sitting>)

    @Query("UPDATE works SET openedAt = :at WHERE id = :work AND coalesce(openedAt, 0) < :at")
    abstract suspend fun opened(work: Long, at: Long)

    /** What this phone has already stays as it is. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addSettings(settings: List<Setting>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addTastes(tastes: List<Taste>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addHidden(hidden: List<Hidden>)

    /**
     * The work each of [books] is on this phone: the one of that name, else what is [known] of it from elsewhere, else
     * the only one with its ISBN, when no other of [books] has that too. One that isn't here yet gets a work that waits: no list shows it, and [Books.add]
     * joins it to the book when a source brings it.
     */
    @Transaction
    open suspend fun worksOf(books: List<Named>, now: Long, known: Map<Named, Long> = emptyMap()): List<Long> {
        val names = books.map { samenessOf(it.title, it.author) }
        val byName = names.filterNotNull().distinct().chunked(MaxVariables).flatMap { named(it) }
            .associate { it.same to it.id }
        val taken = byName.values.toSet() + known.values
        // The files of a set often have one ISBN, that of the set.
        val named = books.zip(names) { book, name -> isbnKey(book.isbn) to (name ?: book.title) }
        val claims = named.groupBy({ (isbn, _) -> isbn }) { (_, name) -> name }
            .filter { (isbn, by) -> isbn != null && by.distinct().size == 1 }
        val byIsbn = claims.keys.filterNotNull().chunked(MaxVariables).flatMap { withIsbn(it) }
            .filter { it.id !in taken }.groupBy { it.isbnKey }
        val made = mutableMapOf<String, Long>()
        return books.zip(names).map { (book, name) ->
            name?.let(byName::get) ?: known[book]
                ?: isbnKey(book.isbn)?.let(byIsbn::get)?.singleOrNull { !differInNumber(it.title, book.title) }?.id
                ?: (if (name == null) withoutAuthor(plainText(book.title)) else null)?.id
                ?: made.getOrPut(name ?: "|${book.title}") { insert(book.waiting(now)) }
        }
    }

    private fun Named.waiting(now: Long) = Work(
        0, title, author, series, seriesNumber, language, now, isbn = isbn, year = year, gone = true
    )

    @Query("SELECT * FROM works WHERE same IN (:names)")
    protected abstract suspend fun named(names: List<String>): List<Work>

    @Query("SELECT * FROM works WHERE isbnKey IN (:keys)")
    protected abstract suspend fun withIsbn(keys: List<String>): List<Work>

    @Query("SELECT * FROM works WHERE gone IN (0, 1) AND sortTitle = :title AND same IS NULL LIMIT 1")
    protected abstract suspend fun withoutAuthor(title: String): Work?

    @Insert
    protected abstract suspend fun insert(work: Work): Long

    private companion object {
        const val MaxVariables = 10_000
    }
}
