package org.bookduet.store

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** What it takes to say which book to read next. The rule itself is in the library. */
@Dao
@Suppress("TooManyFunctions") // One function per question to the database.
abstract class Nexts {
    /** When the newest book came: changes when there is something new to choose from. */
    @Query("SELECT max(addedAt) FROM works WHERE gone = 0")
    abstract fun newest(): Flow<Long?>

    /** Books the reader is in or has finished, and didn't dislike, the last one first. */
    @Query(
        "SELECT works.* FROM $LastRead WHERE gone = 0 " +
            "AND id NOT IN (SELECT work FROM readings WHERE stars < 3) " +
            "AND id NOT IN (SELECT work FROM past WHERE work IS NOT NULL AND stars < 3) " +
            "ORDER BY latest.at DESC LIMIT :limit"
    )
    abstract fun lastRead(limit: Int): Flow<List<Work>>

    /** The last finished parts of series. */
    @Query(
        "SELECT works.* FROM finished JOIN works ON works.id = work WHERE gone = 0 " +
            "AND series IS NOT NULL AND seriesNumber IS NOT NULL " +
            "AND id NOT IN (SELECT work FROM kept_out WHERE work IS NOT NULL) ORDER BY finished.at DESC LIMIT :limit"
    )
    abstract fun lastFinishedInSeries(limit: Int): Flow<List<Work>>

    /** The first part of a series after number [after] that isn't finished. */
    @Transaction
    @Query(
        "SELECT * FROM works WHERE gone = 0 AND series = :series AND author = :author AND seriesNumber > :after " +
            "AND id NOT IN (SELECT work FROM finished) ORDER BY seriesNumber LIMIT 1"
    )
    abstract suspend fun nextPart(series: String, author: String, after: Double): WorkOnShelf?

    /** What [NearQuery] asks. */
    @RawQuery
    internal abstract suspend fun near(query: RoomRawQuery): List<Near>

    @RawQuery
    internal abstract suspend fun numbers(query: RoomRawQuery): String

    /** How many books have each of [genres], and after them how many have any genre at all. */
    suspend fun countGenres(genres: List<String>): List<Int> =
        numbers(NearQuery.count(genres)).split(' ').map { it.toIntOrNull() ?: 0 }

    /** The unread books that share the most [genres], each worth its number; the better loved of equals first. */
    suspend fun nearest(genres: Map<String, Double>, limit: Int): List<Long> =
        if (genres.isEmpty()) emptyList() else near(NearQuery.of(genres, limit)).map { it.id }

    /** The unread books of one author. */
    @Query(
        "SELECT id FROM works WHERE gone = 0 AND sortAuthor = :sortAuthor AND $Unread " +
            "ORDER BY worth DESC LIMIT :limit"
    )
    abstract suspend fun unreadOf(sortAuthor: String, limit: Int): List<Long>

    /** The unread books, the best first. */
    @Query(BestUnread)
    abstract suspend fun bestUnread(limit: Int): List<Long>

    @Query(BestUnread)
    abstract fun bestUnreadNow(limit: Int): Flow<List<Long>>

    /** The books the reader is in, the one opened last first. */
    @Query(
        "SELECT id FROM works JOIN readings ON work = id WHERE gone = 0 AND works.openedAt IS NOT NULL " +
            "AND fraction > 0 AND finishedAt IS NULL AND NOT notMyTaste ORDER BY works.openedAt DESC LIMIT :limit"
    )
    abstract fun openNow(limit: Int): Flow<List<Long>>

    /** The books that came last. A source that was just connected brings a whole library, which is no news. */
    @Query(
        "SELECT id FROM works WHERE gone = 0 AND works.addedAt > (SELECT min(addedAt) FROM connected) + :settling " +
            "AND EXISTS (SELECT 1 FROM copies JOIN connected " +
            "ON connected.id = source WHERE work = works.id AND works.addedAt > connected.addedAt + :settling) " +
            "ORDER BY addedAt DESC, id DESC LIMIT :limit"
    )
    abstract suspend fun newlyAdded(settling: Long, limit: Int): List<Long>

    /** The same, of those that take no more than so many pages or minutes. */
    @Query(
        "SELECT id FROM works WHERE gone = 0 AND (pages BETWEEN 1 AND :pages OR (pages IS NULL " +
            "AND minutes BETWEEN 1 AND :minutes)) AND $Unread ORDER BY worth DESC LIMIT :limit"
    )
    abstract suspend fun shortUnread(pages: Int, minutes: Int, limit: Int): List<Long>

    /** The genres of what the reader reads, one line each, the last book first. */
    @Query(
        "SELECT genres FROM $LastRead WHERE genres IS NOT NULL ORDER BY latest.at DESC LIMIT :limit"
    )
    abstract fun genresRead(limit: Int): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM works WHERE id IN (:works)")
    abstract suspend fun works(works: List<Long>): List<WorkOnShelf>

    /** What the reader thought of authors, from the stars of their books. */
    @Query(
        "SELECT sortAuthor, avg(stars) AS stars FROM readings JOIN works ON works.id = work " +
            "WHERE stars IS NOT NULL GROUP BY sortAuthor"
    )
    abstract suspend fun starsOfAuthors(): List<AuthorStars>

    /** The languages the reader reads in. */
    @Query(
        "SELECT DISTINCT language FROM works WHERE language IS NOT NULL " +
            "AND id IN (SELECT work FROM readings WHERE fraction > 0 UNION SELECT work FROM finished)"
    )
    abstract suspend fun languagesRead(): List<String>

    /** Which of the books with these [Work.same] the reader has, or with [ever] once had. Those there are come last. */
    @Query("SELECT same, id FROM works WHERE (gone = 0 OR :ever) AND same IN (:names) ORDER BY gone DESC")
    abstract suspend fun yoursOf(names: List<String>, ever: Boolean): List<Yours>

    @Query(
        "SELECT called, id, title, author FROM works WHERE (gone = 0 OR :ever) AND called IN (:names) ORDER BY gone, id"
    )
    abstract suspend fun calledAny(names: List<String>, ever: Boolean): List<Called>

    /**
     * The reader's own of the books named by title and author, by its place in [books]. "Wool (Wool Trilogy Series)" is
     * the "Wool" of a shop, though one that is written the very same goes first. With [ever] also those that no source
     * has any more: what the reader thinks of a book outlives it.
     */
    suspend fun yours(books: List<Pair<String, String>>, ever: Boolean = false): Map<Int, Long> {
        val names = books.map { (title, author) -> samenessOf(title, author) }
        val same = names.filterNotNull().distinct().chunked(MaxNames).flatMap { yoursOf(it, ever) }
            .associate { it.same to it.id }
        val others = books.filterIndexed { index, _ -> names[index] !in same }.distinct()
        val called = others.map { calledOf(it.first) }.distinct().chunked(MaxNames).flatMap { calledAny(it, ever) }
            .groupBy { it.called }
        val alike = others.associateWith { (title, author) ->
            called[calledOf(title)]?.find { isSameBook(title, author, it.title, it.author) }?.id
        }
        return books.indices.mapNotNull { at -> (same[names[at]] ?: alike[books[at]])?.let { at to it } }.toMap()
    }

    /** The same of books that each go by several names. The first of them that the reader has counts. */
    suspend fun yoursOfAny(books: List<List<Pair<String, String>>>): Map<Int, Long> {
        val names = books.flatMapIndexed { at, all -> all.map { at to it } }
        val found = yours(names.map { it.second })
        return buildMap { names.forEachIndexed { index, (at, _) -> found[index]?.let { putIfAbsent(at, it) } } }
    }

    /** Books from before [Work.called] was kept. */
    @Query("SELECT '' AS called, id, title, author FROM works WHERE called IS NULL LIMIT :limit")
    protected abstract suspend fun uncalled(limit: Int): List<Called>

    /** Not over what came with a new title in the meantime. */
    @Query("UPDATE works SET called = :called WHERE id = :work AND called IS NULL")
    protected abstract suspend fun call(work: Long, called: String)

    @Transaction
    protected open suspend fun callAll(books: List<Called>) = books.forEach { call(it.id, it.called) }

    /** Fills [Work.called] of the next [limit] books that have none. False when there are none left. */
    suspend fun fillCalled(limit: Int): Boolean {
        val books = uncalled(limit).map { it.copy(called = calledOf(it.title)) }
        callAll(books)
        return books.isNotEmpty()
    }

    companion object {
        private const val MaxNames = 10_000

        /** Not begun, not finished, not refused, and not in a history the reader brought. */
        internal const val Unread =
            "id NOT IN (SELECT work FROM readings WHERE fraction > 0 OR notMyTaste = 1) " +
                "AND id NOT IN (SELECT work FROM finished)"

        /** What the reader is in or has finished, on this phone or in a history they brought, unless it is kept out. */
        private const val LastRead =
            "(SELECT work, max(at) AS at FROM (SELECT work, at FROM finished UNION ALL " +
                "SELECT work, coalesce(openedAt, 0) FROM readings WHERE finishedAt IS NOT NULL OR fraction > 0) " +
                "WHERE work NOT IN (SELECT work FROM kept_out WHERE work IS NOT NULL) GROUP BY work) AS latest " +
                "JOIN works ON works.id = latest.work"

        private const val BestUnread =
            "SELECT id FROM works WHERE gone = 0 AND $Unread ORDER BY worth DESC LIMIT :limit"
    }
}

data class AuthorStars(val sortAuthor: String, val stars: Double)

data class Called(val called: String, val id: Long, val title: String, val author: String)

data class Yours(val same: String, val id: Long)

internal data class Near(val id: Long, val closeness: Double)

/**
 * Looks for genres in all books. Everything it reads is in one index, so that 155,000 books are one short read and not
 * a walk through their descriptions.
 */
internal object NearQuery {
    /** Whether a book has the genre: a whole line of [Work.genres]. */
    private const val Has = "(instr(char(10) || genres || char(10), char(10) || ? || char(10)) > 0)"
    private const val From = "FROM works WHERE gone = 0 AND genres IS NOT NULL"

    fun of(genres: Map<String, Double>, limit: Int): RoomRawQuery {
        val closeness = genres.keys.joinToString(" + ") { "? * $Has" }
        return RoomRawQuery(
            "SELECT id, $closeness AS closeness $From AND closeness > 0 AND ${Nexts.Unread} " +
                "ORDER BY closeness DESC, worth DESC LIMIT $limit"
        ) { statement ->
            genres.entries.forEachIndexed { index, (genre, worth) ->
                statement.bindDouble(index * 2 + 1, worth)
                statement.bindText(index * 2 + 2, genre)
            }
        }
    }

    fun count(genres: List<String>): RoomRawQuery {
        val each = genres.joinToString("") { "coalesce(sum($Has), 0) || ' ' || " }
        return RoomRawQuery("SELECT ${each}count(*) $From") { statement ->
            genres.forEachIndexed { index, genre -> statement.bindText(index + 1, genre) }
        }
    }
}
