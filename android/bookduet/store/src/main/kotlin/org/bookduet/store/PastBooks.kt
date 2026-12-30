package org.bookduet.store

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.DatabaseView
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** The parts of a history the reader can say yes or no to at once. Each book is in one. */
enum class PastGroup { Read, Started, Children, Unopened }

private const val GroupOf =
    "CASE WHEN past.forChildren THEN 'Children' WHEN past.finished OR past.stars IS NOT NULL THEN 'Read' " +
        "WHEN past.opened THEN 'Started' ELSE 'Unopened' END"

/** [Past.same] has every word of the title and the author, plain. Three words are enough to find a book by. */
private const val HasWords = "past.same LIKE :a AND past.same LIKE :b AND past.same LIKE :c"

/**
 * Every book that mustn't shape a suggestion, each once: those a history left out, and those marked "not my taste". A
 * book that one history leaves out and another counts isn't here. Nor is one that was never opened there, but was read
 * here.
 */
@DatabaseView(
    viewName = "kept_out",
    value = "SELECT past.id AS past, past.work, past.title, past.author, past.same, past.`key`, $GroupOf AS part " +
        "FROM past JOIN imports ON imports.id = past.import WHERE imports.done AND NOT past.counts " +
        "AND NOT EXISTS (SELECT 1 FROM past AS other JOIN imports AS its ON its.id = other.import " +
        "WHERE other.same = past.same AND its.done AND (other.counts OR other.id < past.id)) " +
        "AND NOT ($GroupOf = 'Unopened' AND EXISTS (SELECT 1 FROM works JOIN readings ON readings.work = works.id " +
        "WHERE (works.id = past.work OR works.same = past.same) AND NOT notMyTaste AND fraction > 0)) " +
        "UNION ALL SELECT NULL, works.id, works.title, works.author, coalesce(works.same, works.sortTitle), NULL, " +
        "'Read' FROM readings JOIN works ON works.id = readings.work WHERE readings.notMyTaste " +
        "AND NOT EXISTS (SELECT 1 FROM past JOIN imports ON imports.id = past.import " +
        "WHERE (past.work = works.id OR past.same = works.same) AND imports.done AND NOT past.counts)"
)
data class KeptOut(
    /** Null when only the reader's own library knows it. */
    val past: Long?,
    val work: Long?,
    val title: String,
    val author: String,
    val same: String,
    val key: String?,
    val part: PastGroup
)

data class PastPartRow(val part: PastGroup, val books: Int, val counting: Int)

data class PastAuthorRow(val author: String, val books: Int, val counting: Int, val forChildren: Boolean)

/** One book, or all of an author's when [books] is more than one: then [title] is only the first of them. */
data class KeptOutRow(
    val author: String,
    val books: Int,
    val title: String,
    val past: Long?,
    val work: Long?,
    val key: String?,
    val same: String
)

/** What became of the books of an [Import]. The first three are of those that count. */
data class PastOutcome(val found: Int, val unsure: Int, val unknown: Int, val out: Int)

/** What a history added to the statistics: the books finished, and the time spent. */
data class PastGiven(
    val finished: Int = 0,
    val millis: Long = 0,
    val firstRead: Long? = null,
    val firstFinished: Long? = null
) {
    val since: Long? get() = listOfNotNull(firstRead, firstFinished).minOrNull()
}

data class ImportRow(@Embedded val from: Import, val books: Int, val counting: Int)

data class NamedWork(val id: Long, val title: String, val author: String, val genres: String?, val isbn: String?)

/** Which book a [Past] is, by what was found out of it. */
data class PastMatch(val id: Long, val match: Match, val work: Long?, val key: String?)

/** What a [Past] gave, with the other columns left as they are: the reader may change these meanwhile. */
data class PastGift(
    val id: Long,
    val gaveTo: Long?,
    val gaveStart: Long? = null,
    val gaveFinish: Long? = null,
    val gaveStars: Int? = null,
    val tookFinish: Long? = null
)

data class NoteInWork(@Embedded val note: PastNote, val work: Long)

/** What a suggestion can start from: a book of the reader's own, or one of their history. */
data class PastSignal(
    val title: String,
    val author: String,
    val isbn: String?,
    val language: String?,
    val key: String?,
    val same: String,
    val stars: Double?,
    val finished: Boolean,
    val at: Long?
)

/** The books of a reading history, from the first look at it to what suggestions make of them. */
@Dao
@Suppress("TooManyFunctions") // One function per question to the database.
abstract class PastBooks {

    // How much there is

    @Query(
        "SELECT imports.*, count(past.id) AS books, coalesce(sum(past.counts), 0) AS counting FROM imports " +
            "LEFT JOIN past ON past.import = imports.id WHERE format NOT IN ('${Import.Liked}', '${Import.Said}') " +
            "GROUP BY imports.id ORDER BY imports.at DESC, imports.id DESC"
    )
    abstract fun imports(): Flow<List<ImportRow>>

    @Query("SELECT * FROM imports WHERE id = :import")
    abstract fun brought(import: Long): Flow<Import?>

    @Query(
        "SELECT $GroupOf AS part, count(*) AS books, sum(counts) AS counting FROM past WHERE import = :import " +
            "GROUP BY 1"
    )
    abstract fun parts(import: Long): Flow<List<PastPartRow>>

    @Query("SELECT count(*) FROM past WHERE import = :import AND counts")
    abstract fun counting(import: Long): Flow<Int>

    @Query(
        "SELECT coalesce(sum(counts AND `match` = 'Found'), 0) AS found, " +
            "coalesce(sum(counts AND `match` = 'Unsure'), 0) AS unsure, " +
            "coalesce(sum(counts AND `match` IN ('None', 'Refused')), 0) AS unknown, " +
            "coalesce(sum(NOT counts), 0) AS `out` FROM past WHERE import = :import"
    )
    abstract fun outcome(import: Long): Flow<PastOutcome>

    // Its books, a page at a time

    @Query(
        "SELECT author, count(*) AS books, sum(counts) AS counting, min(forChildren) AS forChildren FROM past " +
            "WHERE import = :import AND (:a = '%' OR author IN " +
            "(SELECT author FROM past WHERE import = :import AND $HasWords)) " +
            "GROUP BY author ORDER BY books DESC, author"
    )
    abstract fun authors(import: Long, a: String, b: String, c: String): PagingSource<Int, PastAuthorRow>

    @Query("SELECT * FROM past WHERE import = :import AND author = :author ORDER BY counts DESC, title LIMIT 500")
    abstract fun byAuthor(import: Long, author: String): Flow<List<Past>>

    @Query(
        "SELECT * FROM past WHERE import = :import AND (:part IS NULL OR $GroupOf = :part) AND $HasWords " +
            "ORDER BY title, author"
    )
    abstract fun books(import: Long, part: PastGroup?, a: String, b: String, c: String): PagingSource<Int, Past>

    @Query("SELECT * FROM past WHERE import = :import AND counts AND `match` IN (:matches) ORDER BY title, author")
    abstract fun matched(import: Long, matches: List<Match>): PagingSource<Int, Past>

    @Query("SELECT * FROM past WHERE import = :import AND counts AND `match` = 'Unsure' ORDER BY id LIMIT 1")
    abstract fun nextUnsure(import: Long): Flow<Past?>

    // What counts

    @Query("UPDATE past SET counts = :counts WHERE import = :import AND $GroupOf = :part")
    abstract suspend fun countPart(import: Long, part: PastGroup, counts: Boolean)

    @Query("UPDATE past SET counts = :counts WHERE import = :import AND author = :author")
    abstract suspend fun countAuthor(import: Long, author: String, counts: Boolean)

    @Query("UPDATE past SET counts = :counts WHERE id IN (:books)")
    abstract suspend fun count(books: List<Long>, counts: Boolean)

    // Which books they are

    /** Its books that are or were the reader's own, by title and author. */
    @Query(
        "UPDATE past SET `match` = 'Found', work = (SELECT min(id) FROM works WHERE works.same = past.same) " +
            "WHERE import = :import AND `match` = 'None' AND same IN (SELECT same FROM works WHERE same = past.same " +
            // One that only waits is no more than a name either.
            "AND (gone = 0 OR id NOT IN (SELECT gaveTo FROM past AS its WHERE gaveTo IS NOT NULL)))"
    )
    abstract suspend fun matchOwn(import: Long)

    @Query("SELECT * FROM past WHERE import = :import AND `match` = 'None' ORDER BY id")
    abstract suspend fun unmatched(import: Long): List<Past>

    @Query("SELECT * FROM past WHERE import = :import AND counts AND `match` = 'None' ORDER BY id")
    abstract suspend fun unknown(import: Long): List<Past>

    @Update(entity = Past::class)
    abstract suspend fun setMatches(books: List<PastMatch>)

    @Query("SELECT id FROM past WHERE id IN (:books) AND `match` = 'None'")
    protected abstract suspend fun stillUnknown(books: List<Long>): List<Long>

    /** What the server says of [books], except where the reader was quicker. */
    @Transaction
    open suspend fun recognise(books: List<PastMatch>) {
        val unknown = stillUnknown(books.map { it.id }).toSet()
        setMatches(books.filter { it.id in unknown })
    }

    @Query("SELECT id, title, author, genres, isbn FROM works WHERE gone = 0 AND sortTitle IN (:plainTitles)")
    abstract suspend fun ownByTitle(plainTitles: List<String>): List<NamedWork>

    @Query("SELECT id, title, author, genres, isbn FROM works WHERE replace(isbn, '-', '') IN (:isbns)")
    abstract suspend fun ownByIsbn(isbns: List<String>): List<NamedWork>

    @Query(
        "SELECT id, title, author, genres, isbn FROM works WHERE genres IS NOT NULL " +
            "AND id IN (SELECT work FROM past WHERE import = :import)"
    )
    abstract suspend fun ownWithGenres(import: Long): List<NamedWork>

    @Query("SELECT * FROM elsewhere WHERE `key` = :key")
    abstract suspend fun known(key: String): Other?

    @Query("SELECT * FROM past WHERE import = :import")
    abstract suspend fun all(import: Long): List<Past>

    @Query("SELECT * FROM past WHERE id = :id")
    abstract suspend fun past(id: Long): Past?

    @Insert
    protected abstract suspend fun add(books: List<Past>)

    @Update
    abstract suspend fun change(books: List<Past>)

    /** New rows and changed ones at once, so that a history is never half there. */
    @Transaction
    open suspend fun keep(books: List<Past>) {
        val (new, known) = books.partition { it.id == 0L }
        add(new)
        change(known)
    }

    @Query("DELETE FROM past WHERE id = :id")
    abstract suspend fun delete(id: Long)

    // What it gives to what the reader read here

    /**
     * The books that count and of which there is something to give. Those with a day first. What the reader only said
     * here has no day, and is no more than a word to go by.
     */
    @Query(
        "SELECT * FROM past WHERE import = :import AND counts AND (finished OR stars IS NOT NULL OR same IN " +
            "(SELECT same FROM past_sittings WHERE import = :import)) AND (finishedAt IS NOT NULL OR NOT EXISTS " +
            "(SELECT 1 FROM imports WHERE id = :import AND format = '${Import.Said}')) " +
            "ORDER BY finishedAt IS NULL, id"
    )
    abstract suspend fun giving(import: Long): List<Past>

    @Query("SELECT * FROM past WHERE import = :import AND gaveTo IS NOT NULL")
    abstract suspend fun gave(import: Long): List<Past>

    /** Everything that was given to [works], from any history. */
    @Query("SELECT * FROM past WHERE gaveTo IN (:works)")
    abstract suspend fun givers(works: List<Long>): List<Past>

    @Query("SELECT id FROM works WHERE id IN (:works)")
    abstract suspend fun existing(works: List<Long>): List<Long>

    /**
     * Those of [works] the reader only ticked off here as read, without reading them here: then a history knows
     * better when that was. A date before the book came to this phone was chosen with care.
     */
    @Query(
        "SELECT id FROM works JOIN readings ON work = id WHERE id IN (:works) AND finishedAt > addedAt AND $Look > " +
            "(SELECT coalesce(sum(millis), 0) FROM sittings WHERE work = works.id AND sittings.id NOT LIKE '$OfPast%')"
    )
    abstract suspend fun onlyTicked(works: List<Long>): List<Long>

    /** What a work that only waits for its book can show meanwhile. */
    @Query(
        "UPDATE works SET genres = coalesce(genres, (SELECT genres FROM past WHERE gaveTo = works.id " +
            "AND genres IS NOT NULL LIMIT 1)), cover = coalesce(cover, (SELECT cover FROM elsewhere JOIN past " +
            "ON past.`key` = elsewhere.`key` WHERE gaveTo = works.id AND `match` = 'Found' AND cover IS NOT NULL " +
            "LIMIT 1)) WHERE gone = 1 AND id IN (SELECT gaveTo FROM past WHERE import = :import)"
    )
    abstract suspend fun describeWaiting(import: Long)

    /** Those of [works] that nobody has or did anything with. */
    @Query(
        "DELETE FROM works WHERE id IN (:works) AND gone = 1 AND id NOT IN (SELECT work FROM copies) " +
            "AND id NOT IN (SELECT work FROM readings) AND id NOT IN (SELECT work FROM places) " +
            "AND id NOT IN (SELECT work FROM marks) AND id NOT IN (SELECT work FROM sittings) " +
            "AND id NOT IN (SELECT work FROM listed WHERE work IS NOT NULL) " +
            "AND id NOT IN (SELECT work FROM past WHERE work IS NOT NULL) " +
            "AND id NOT IN (SELECT gaveTo FROM past WHERE gaveTo IS NOT NULL)"
    )
    abstract suspend fun deleteUnused(works: List<Long>)

    // When its books were read

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addSittings(sittings: List<PastSitting>)

    @Query("SELECT * FROM past_sittings WHERE import = :import ORDER BY startedAt")
    abstract suspend fun sittings(import: Long): List<PastSitting>

    @Query("DELETE FROM past_sittings WHERE import = :import AND same = :same")
    protected abstract suspend fun deleteSittings(import: Long, same: String)

    /** What its notes and sittings call their books, which may have got a better name since. */
    @Query(
        "SELECT same FROM past_notes WHERE import = :import UNION SELECT same FROM past_sittings WHERE import = :import"
    )
    abstract suspend fun namesInUse(import: Long): List<String>

    @Query("UPDATE past_notes SET same = :new WHERE import = :import AND same = :old")
    protected abstract suspend fun renameNotes(import: Long, old: String, new: String)

    @Query("UPDATE OR IGNORE past_sittings SET same = :new WHERE import = :import AND same = :old")
    protected abstract suspend fun renameSittings(import: Long, old: String, new: String)

    /** What it gave to [Sittings] has to be taken back before. */
    @Transaction
    open suspend fun rename(import: Long, old: String, new: String) {
        renameNotes(import, old, new)
        renameSittings(import, old, new)
        deleteSittings(import, old)
    }

    @Query("DELETE FROM sittings WHERE id IN (SELECT $SittingOfPast FROM past_sittings WHERE import = :import)")
    abstract suspend fun takeSittings(import: Long)

    @Query("DELETE FROM past_sittings WHERE import = :import")
    protected abstract suspend fun deleteAllSittings(import: Long)

    /** [sittings] are all there is. They are given anew after this. */
    @Transaction
    open suspend fun replaceSittings(import: Long, sittings: List<PastSitting>) {
        takeSittings(import)
        deleteAllSittings(import)
        addSittings(sittings)
    }

    /**
     * What the reader did here at the same time stays, and so does what another history gave: the same reading may be
     * in both.
     */
    @Query(
        "INSERT OR IGNORE INTO sittings (id, work, kind, startedAt, endedAt, millis, pages, sent, utcOffset) " +
            "SELECT $SittingOfPast, past.gaveTo, kind, past_sittings.startedAt, endedAt, millis, 0, 1, utcOffset " +
            "FROM past_sittings JOIN past ON past.import = past_sittings.import AND past.same = past_sittings.same " +
            "WHERE past.import = :import AND past.counts AND past.gaveTo IN (SELECT id FROM works) " +
            "AND NOT EXISTS (SELECT 1 FROM sittings AS own WHERE own.kind = past_sittings.kind " +
            "AND own.startedAt < past_sittings.endedAt AND own.endedAt > past_sittings.startedAt " +
            "AND own.startedAt > past_sittings.startedAt - $LongestSitting)"
    )
    protected abstract suspend fun addGivenSittings(import: Long)

    @Transaction
    open suspend fun giveSittings(import: Long) {
        takeSittings(import)
        addGivenSittings(import)
    }

    /** What [import] added to the statistics. */
    @Query(
        "SELECT (SELECT count(DISTINCT gaveTo) FROM past WHERE import = :import AND counts AND finished) " +
            "AS finished, (SELECT min(finishedAt) FROM past WHERE import = :import AND counts) AS firstFinished, " +
            "coalesce(sum(millis), 0) AS millis, min(startedAt) AS firstRead FROM sittings " +
            "WHERE id IN (SELECT $SittingOfPast FROM past_sittings WHERE import = :import)"
    )
    abstract fun given(import: Long): Flow<PastGiven>

    @Query("SELECT * FROM readings WHERE work IN (:works)")
    abstract suspend fun readings(works: List<Long>): List<Reading>

    @Upsert
    protected abstract suspend fun put(readings: List<Reading>)

    @Query("DELETE FROM readings WHERE work IN (:works)")
    protected abstract suspend fun deleteReadings(works: List<Long>)

    @Update(entity = Past::class)
    protected abstract suspend fun setGifts(gifts: List<PastGift>)

    @Query(
        "UPDATE OR IGNORE readings SET work = :to WHERE work = :from AND EXISTS " +
            "(SELECT 1 FROM works WHERE id = :from AND gone = 1 AND id NOT IN (SELECT work FROM copies)) " +
            "AND NOT EXISTS (SELECT 1 FROM past WHERE gaveTo = :from)"
    )
    protected abstract suspend fun moveReading(from: Long, to: Long)

    /** What the reader said of works that only waited, once it is known which books they are. */
    @Transaction
    open suspend fun moveReadings(works: List<Pair<Long, Long>>) = works.forEach { (from, to) -> moveReading(from, to) }

    /**
     * Both sides at once: a phone that stops in between must not forget what an import wrote. A reading that says
     * nothing any more is deleted.
     */
    @Transaction
    open suspend fun give(readings: List<Reading>, gifts: List<PastGift>) {
        val (empty, kept) = readings.partition { it == Reading(it.work) }
        put(kept)
        deleteReadings(empty.map { it.work })
        setGifts(gifts)
    }

    // What was marked in them

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addNotes(notes: List<PastNote>)

    @Query("SELECT * FROM past_notes WHERE import = :import")
    abstract suspend fun notes(import: Long): List<PastNote>

    @Query(
        "SELECT past_notes.*, past.work FROM past_notes " +
            "JOIN past ON past.import = past_notes.import AND past.same = past_notes.same " +
            "WHERE past.import = :import AND past.`match` = 'Found' AND past.work IN (SELECT id FROM works)"
    )
    protected abstract suspend fun notesInWorks(import: Long): List<NoteInWork>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun addMarks(marks: List<Mark>)

    @Delete
    protected abstract suspend fun deleteNotes(notes: List<PastNote>)

    /** The marks of histories in the books of [import]. */
    @Query(
        "SELECT marks.id, NOT marks.deleted AND EXISTS (SELECT 1 FROM imports WHERE id != :import " +
            "AND marks.id LIKE '$MarkOfPast' || imports.id || ':%') AS ofOther " +
            "FROM marks JOIN past ON past.work = marks.work WHERE import = :import AND marks.id LIKE '$MarkOfPast%'"
    )
    protected abstract suspend fun marksIn(import: Long): List<MarkThere>

    /**
     * What was marked in the books that are known by now becomes the reader's. What is a mark already stays so, also
     * one that another phone made of the same history, and one that the reader threw away. What another history here
     * has marked waits, as that one may be taken out.
     */
    @Transaction
    open suspend fun moveNotes(import: Long) {
        val found = notesInWorks(import)
        val there = if (found.isEmpty()) emptyMap() else marksIn(import).groupBy { noteOf(it.id) }
        addMarks(found.filter { it.note.id !in there }.map { (note, work) -> note.toMark(work) })
        deleteNotes(found.map { it.note }.filterNot { note -> there[note.id].orEmpty().any { it.ofOther } })
    }

    /** The marks [import] made, except those the reader changed: a note of their own, or another colour. */
    @Query("DELETE FROM marks WHERE id LIKE '$MarkOfPast' || :import || ':%' AND changedAt = madeAt")
    abstract suspend fun deleteMarks(import: Long)

    /** Both are the same history, and the notes that [from] has more go to [into]. */
    @Query("UPDATE OR IGNORE past_notes SET import = :into WHERE import = :from")
    abstract suspend fun passNotes(from: Long, into: Long)

    // What the phone knows of the books of a source, for a history from there

    /** The books of [source] that were opened, then with [all] the newest of the others. */
    @Query(
        "SELECT works.id, works.title, works.author, works.isbn, works.genres, works.series, " +
            "min(copies.`key`) AS `key`, readings.startedAt, readings.finishedAt, readings.stars, " +
            "max(coalesce(readings.fraction, 0), coalesce(max(places.fraction), 0)) AS fraction, " +
            "max(places.seenAt) AS seenAt, readings.work IS NOT NULL OR places.work IS NOT NULL AS touched " +
            "FROM copies JOIN works ON works.id = copies.work LEFT JOIN readings ON readings.work = works.id " +
            "LEFT JOIN places ON places.work = works.id WHERE copies.source = :source " +
            "GROUP BY works.id HAVING touched OR :all ORDER BY touched DESC, works.addedAt DESC LIMIT :limit"
    )
    abstract suspend fun ofSource(source: String, all: Boolean, limit: Int): List<SourceBook>

    // What is kept out

    @Query("SELECT count(*) FROM kept_out")
    abstract fun keptOutCount(): Flow<Int>

    @Query("SELECT count(*) FROM kept_out WHERE part = 'Unopened'")
    abstract fun neverOpenedCount(): Flow<Int>

    @Query(
        "SELECT author, count(*) AS books, min(title) AS title, past, work, `key`, same FROM kept_out " +
            "WHERE part != 'Unopened' AND same LIKE :a AND same LIKE :b AND same LIKE :c " +
            "GROUP BY CASE WHEN author = '' THEN same ELSE author END ORDER BY books DESC, title"
    )
    abstract fun keptOut(a: String, b: String, c: String): PagingSource<Int, KeptOutRow>

    @Query("SELECT * FROM kept_out WHERE part != 'Unopened' AND author = :author ORDER BY title LIMIT 500")
    abstract fun keptOutBy(author: String): Flow<List<KeptOut>>

    @Query(
        "SELECT * FROM kept_out WHERE part = 'Unopened' AND same LIKE :a AND same LIKE :b AND same LIKE :c " +
            "ORDER BY title"
    )
    abstract fun neverOpened(a: String, b: String, c: String): PagingSource<Int, KeptOut>

    @Query("SELECT * FROM kept_out WHERE part = :part")
    abstract suspend fun keptOutIn(part: PastGroup): List<KeptOut>

    /** The rows that keep these out, in every history. */
    @Query("SELECT id FROM past WHERE same IN (:same) AND NOT counts")
    abstract suspend fun leftOut(same: List<String>): List<Long>

    @Query("UPDATE readings SET notMyTaste = :not WHERE work IN (:works)")
    abstract suspend fun notMyTaste(works: List<Long>, not: Boolean)

    /** The names of the books not to suggest: those kept out, but not those only bought and never opened. */
    @Query("SELECT DISTINCT same FROM kept_out WHERE part != 'Unopened'")
    abstract fun refused(): Flow<List<String>>

    /** The names of the books read, elsewhere or here. */
    @Query(
        "SELECT same FROM past JOIN imports ON imports.id = past.import WHERE imports.done AND finished " +
            "UNION SELECT coalesce(works.same, works.sortTitle) FROM readings JOIN works ON works.id = work " +
            "WHERE readings.finishedAt IS NOT NULL"
    )
    abstract fun read(): Flow<List<String>>

    /** What the reader said here of a book they don't have. */
    @Query(
        "SELECT past.* FROM past JOIN imports ON imports.id = past.import " +
            "WHERE format = '${Import.Said}' AND same = :same LIMIT 1"
    )
    abstract fun said(same: String): Flow<Past?>

    // What suggestions start from

    /** Only the day of a book that isn't finished: the question must not change with every page. */
    @Query(
        "SELECT works.title, works.author, works.isbn, works.language, NULL AS `key`, " +
            "coalesce(works.same, works.sortTitle) AS same, CAST(readings.stars AS REAL) AS stars, " +
            "readings.finishedAt IS NOT NULL AS finished, " +
            "coalesce(readings.finishedAt, readings.openedAt / 86400000 * 86400000) AS at " +
            "FROM readings JOIN works ON works.id = readings.work " +
            "WHERE (readings.finishedAt IS NOT NULL OR readings.stars IS NOT NULL) " +
            "AND NOT readings.notMyTaste AND works.id NOT IN (SELECT work FROM kept_out WHERE work IS NOT NULL) " +
            // Those that wait are in the history they come from.
            "AND NOT (gone = 1 AND works.id IN (SELECT gaveTo FROM past WHERE gaveTo IS NOT NULL)) " +
            "AND coalesce(works.same, works.sortTitle) NOT IN (SELECT same FROM kept_out)"
    )
    abstract suspend fun ownSignals(): List<PastSignal>

    @Query(
        "SELECT coalesce(works.title, past.title) AS title, coalesce(works.author, past.author) AS author, " +
            "coalesce(past.isbn, works.isbn) AS isbn, works.language, " +
            "CASE WHEN past.`match` != 'Unsure' THEN past.`key` END AS `key`, " +
            "coalesce(works.same, past.same) AS same, coalesce(CAST(said.stars AS REAL), past.stars) AS stars, " +
            "past.finished, " +
            "coalesce(past.finishedAt, past.startedAt) AS at " +
            "FROM past JOIN imports ON imports.id = past.import " +
            "LEFT JOIN works ON works.id = past.work AND past.`match` != 'Unsure' " +
            "LEFT JOIN readings AS said ON said.work = past.gaveTo " +
            "WHERE imports.done AND past.counts " +
            "AND (format != '${Import.Said}' OR past.finished OR past.stars IS NOT NULL) " +
            "AND NOT EXISTS (SELECT 1 FROM works AS mine JOIN readings ON readings.work = mine.id " +
            "WHERE notMyTaste AND (mine.id IN (works.id, past.gaveTo) OR mine.same = past.same))"
    )
    abstract suspend fun pastSignals(): List<PastSignal>

    @Query("SELECT DISTINCT `key` FROM kept_out WHERE `key` IS NOT NULL")
    abstract suspend fun keptOutKeys(): List<String>

    // What is offered to like, and what was picked

    @Query(
        "SELECT past.* FROM past JOIN imports ON imports.id = past.import WHERE format = '${Import.Liked}' " +
            "ORDER BY past.id"
    )
    abstract fun liked(): Flow<List<Past>>

    @Query(
        "SELECT DISTINCT genres FROM works WHERE gone = 0 AND " +
            "(genres LIKE '%' || :text || '%' OR genres LIKE '%' || :capital || '%') LIMIT 200"
    )
    abstract suspend fun genresWith(text: String, capital: String): List<String>

    /** Whose books the reader finished, here or in a history that counts, most first. One may be there by two names. */
    @Query(
        "SELECT min(author) FROM (SELECT sortAuthor AS plain, author FROM finished JOIN works ON works.id = work " +
            "WHERE work NOT IN (SELECT work FROM kept_out WHERE work IS NOT NULL) UNION ALL " +
            "SELECT past.author, past.author FROM past JOIN imports ON imports.id = past.import " +
            "WHERE imports.done AND past.counts AND past.finished AND past.work IS NULL AND past.gaveTo IS NULL) " +
            "WHERE author != '' GROUP BY plain ORDER BY count(*) DESC, plain LIMIT :limit"
    )
    abstract fun authorsRead(limit: Int): Flow<List<String>>

    /** Whose name has a word starting with [plain]. */
    @Query(
        "SELECT author FROM works WHERE gone = 0 AND author != '' " +
            "AND (sortAuthor LIKE :plain || '%' OR sortAuthor LIKE '% ' || :plain || '%') " +
            "GROUP BY sortAuthor ORDER BY count(*) DESC LIMIT :limit"
    )
    abstract suspend fun authorsWith(plain: String, limit: Int): List<String>

    /** The reader's own books that many people know, the first to offer when asking what they liked. */
    @Query("SELECT * FROM works WHERE gone = 0 ORDER BY openedAt DESC, worth DESC LIMIT :limit")
    abstract suspend fun wellKnown(limit: Int): List<Work>
}

/** A book of a source, and what the phone knows of the reader in it. */
data class SourceBook(
    val id: Long,
    /** What the source calls it. */
    val key: String,
    val title: String,
    val author: String,
    val isbn: String?,
    val genres: String?,
    val series: String?,
    val startedAt: Long?,
    val finishedAt: Long?,
    val stars: Int?,
    val fraction: Double,
    val seenAt: Long?,
    val touched: Boolean
)

private const val MarkOfPast = "past:"
private const val MarkOfCopy = "${MarkOfPast}copy:"

/** A mark in a book of an [Import], and whether another one made it, which is still there. */
data class MarkThere(val id: String, val ofOther: Boolean)

/** The [PastNote.id] that a mark was made of. */
private fun noteOf(mark: String) = mark.substringAfterLast(':')

/**
 * For a mark of another phone, in a book with the marks [here]. An import of that number is another one here, and must
 * not take the mark with it. One that a history made here of the same words is the same mark.
 */
fun markOfCopy(id: String, here: List<String>): String = when {
    id in here || !id.startsWith(MarkOfPast) -> id
    else -> here.find { it.startsWith(MarkOfPast) && noteOf(it) == noteOf(id) }
        ?: (MarkOfCopy + id.removePrefix(MarkOfPast).removePrefix("copy:"))
}

/** How the id of a [Sitting] begins that a history gave. */
internal const val OfPast = "past:"

/** The same in every history and on every phone. */
private const val SittingOfPast = "'$OfPast' || kind || ':' || past_sittings.startedAt || ':' || past_sittings.same"

/** In milliseconds. Of two sittings at the same time none began earlier than this. */
private const val LongestSitting = 2 * 86_400_000L

/** In milliseconds: with less than this the reader only looked into a book. */
private const val Look = 600_000

/** Another app's place can't be found here, so [Mark.at] stays empty. It isn't sent: no server has the place. */
private fun PastNote.toMark(work: Long) = Mark(
    id = "$MarkOfPast$import:$id",
    work = work,
    kind = MarkKind.Highlight,
    at = "",
    fraction = 0.0,
    text = text,
    note = note,
    madeAt = madeAt,
    sent = true
)

/** What [PastBooks] looks for: the first three words of [text], or anything. */
fun wordsToFind(text: String): List<String> = List(
    WordsToFind
) { n -> plainText(text).split(' ').filter { it.isNotEmpty() }.getOrNull(n)?.let { "%$it%" } ?: "%" }

private const val WordsToFind = 3
