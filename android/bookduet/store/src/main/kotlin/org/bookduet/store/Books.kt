package org.bookduet.store

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Relation
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A book a source has. [key] is what the source calls it, whatever the number of [files]. */
data class FoundBook(
    val key: String,
    val title: String,
    val author: String,
    val files: List<FoundFile>,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    val about: String? = null,
    val genres: List<String> = emptyList(),
    val pages: Int? = null,
    val minutes: Int? = null,
    val year: Int? = null,
    val isbn: String? = null,
    val cover: String? = null,
    /** For a book in the public domain, which it is by this year. */
    val authorDied: Int? = null
)

data class FoundFile(
    val format: String,
    val bytes: Long? = null,
    val narrator: String? = null,
    val minutes: Int? = null,
    val pages: Int? = null,
    val edition: String? = null,
    val saved: String? = null
)

data class FormatCount(val format: String, val count: Int)
/** A file, and the book it is of. */
data class CopyOfWork(
    @Embedded val copy: Copy,
    @Relation(parentColumn = "work", entityColumn = "id") val work: Work
)

/** The [score] of a work, or that it has none. */
data class Scored(val work: Long, val score: Double?, val ratings: Int, val at: Long? = null)

/** The score a work has now. [work] says what it was when it was asked about. */
data class NewScore(val work: WorkName, val score: Double, val ratings: Int)

/** What others call a book, and what they were last said to think of it. */
data class WorkName(
    val id: Long,
    val title: String,
    val author: String,
    val isbn: String?,
    val language: String?,
    val score: Double?,
    val ratings: Int
)

data class FinishedCopy(val copy: Long, val at: Long)

private fun FoundBook.withAuthor() = copy(author = authorIn(author))

private fun FoundBook.toWork(now: Long) = Work(
    0, title, author, series, seriesNumber, language, now, about = about, genres = genresText(), pages = pages,
    minutes = minutes, year = year, isbn = isbn, cover = cover
)

private fun FoundBook.genresText() = genresText(genres)

/** What another copy knows of the same book, added where nothing was known. */
private fun Work.filledFrom(book: FoundBook) = copy(
    series = series ?: book.series, seriesNumber = seriesNumber ?: book.seriesNumber,
    language = language ?: book.language, about = about ?: book.about, genres = genres ?: book.genresText(),
    pages = pages ?: book.pages, minutes = minutes ?: book.minutes, year = year ?: book.year,
    isbn = isbn ?: book.isbn, isbnKey = isbnKey ?: isbnKey(book.isbn), cover = cover ?: book.cover, gone = false
)

/** What the only source of a book says of it now. */
private fun Work.correctedBy(book: FoundBook) = book.toWork(addedAt)
    .copy(
        id = id, openedAt = openedAt, score = score, ratings = ratings, worth = worth,
        cover = book.cover ?: cover,
        // Under another name the sites may know it.
        scoredAt = scoredAt.takeIf { title == book.title && author == book.author }
    )

private fun Work.isSame(book: FoundBook) = plainText(title) == plainText(book.title) &&
    samenessOf(title, author) == samenessOf(book.title, book.author) ||
    isbnKey(isbn).let { it != null && it == isbnKey(book.isbn) }

private fun Work.words() = Words(id, wordsOf(listOfNotNull(title, author, series).joinToString(" ")))

private fun FoundFile.toCopy(work: Long, source: String, key: String, now: Long) =
    Copy(0, work, source, key, format, bytes, narrator, minutes, pages, edition, saved, now)

internal data class Waiting(val id: Long, val isbnKey: String?, val sortTitle: String, val same: String?)

@Dao
@Suppress("TooManyFunctions") // One function per question to the database.
abstract class Books {

    /**
     * Adds what [source] has now. A book another source has too, by title and author, becomes one more copy of it; what
     * the source corrected is corrected here. A book without a file is left out: there is nothing to open.
     */
    @Transaction
    open suspend fun add(source: String, found: List<FoundBook>, now: Long) {
        val books = found.filter { it.files.isNotEmpty() }.distinctBy { it.key }.map { it.withAuthor() }
        val stored = books.map { it.key }.chunked(MaxVariables).flatMap { copiesOf(source, it) }.groupBy { it.key }
        val known = known(books, stored)
        val new = books.filter { it.key !in known }.groupBy { samenessOf(it.title, it.author) ?: it.key }.values
        val made = new.map { same -> same.drop(1).fold(same.first().toWork(now), Work::filledFrom) }
        val works = made.zip(insertWorks(made)) { work, id -> work.copy(id = id) }
        insertWords(works.map { it.words() })
        val workOf = known.mapValues { it.value.id } +
            new.zip(works).flatMap { (same, work) -> same.map { it.key to work.id } }
        val files = books.flatMap { book ->
            val before = stored[book.key].orEmpty().associateBy { it.format }
            book.files.distinctBy { it.format }.map { file ->
                val copy = file.toCopy(workOf.getValue(book.key), source, book.key, now)
                before[file.format]?.let { copy.copy(id = it.id, saved = copy.saved ?: it.saved) } ?: copy
            }
        }
        upsertCopies(files)
    }

    /** The works that [books] are copies of, brought up to date, by the key of the book. */
    private suspend fun known(books: List<FoundBook>, stored: Map<String, List<Copy>>): Map<String, Work> {
        val byId = stored.values.map { it.first().work }.distinct().chunked(MaxVariables).flatMap { works(it) }
            .associateBy { it.work.id }
        val names = books.filter { it.key !in stored }.mapNotNull { samenessOf(it.title, it.author) }.distinct()
        val byName = names.chunked(MaxVariables).flatMap { sameAs(it) }.associateBy { it.same }
        val waiting = waitingFor(
            books.filter { it.key !in stored && samenessOf(it.title, it.author) !in byName },
            byName.values.map { it.id }.toSet()
        )
        val changed = mutableMapOf<Long, Work>()
        val known = books.mapNotNull { book ->
            val own = stored[book.key]?.let { byId.getValue(it.first().work) }
            val before = own?.work ?: samenessOf(book.title, book.author)?.let(byName::get) ?: waiting[book.key]
                ?: return@mapNotNull null
            val onlyHere = own != null && own.copies.all { it.key == book.key && it.source == own.copies[0].source }
            val latest = changed[before.id] ?: before
            val now = if (onlyHere) latest.correctedBy(book) else latest.filledFrom(book)
            if (now != before) changed[before.id] = now
            book.key to now
        }.toMap()
        updateWorks(changed.values.toList())
        deleteWords(changed.keys.toList())
        insertWords(changed.values.map { it.words() })
        return known
    }

    /**
     * [source] is at another address now, and [found] is what it has there. When it calls another book by a key it had
     * before, it isn't the server it was: of the old book only what is on the phone stays, as when a source is removed.
     */
    @Transaction
    open suspend fun letGoOthers(source: String, found: List<FoundBook>) {
        val books = found.associate { it.key to it.withAuthor() }
        val copies = books.keys.chunked(MaxVariables).flatMap { copiesOf(source, it) }
        val works = copies.map { it.work }.distinct().chunked(MaxVariables).flatMap { works(it) }
            .associate { it.work.id to it.work }
        copies.filterNot { works.getValue(it.work).isSame(books.getValue(it.key)) }.map { it.id }
            .chunked(MaxVariables).forEach {
                leaveSaved(it)
                deleteUnsaved(it)
            }
    }

    /** [source] still has the books it calls [keys]. */
    @Transaction
    open suspend fun seen(source: String, keys: Collection<String>, now: Long) =
        keys.chunked(MaxVariables).forEach { setSeen(source, it, now) }

    /**
     * The works without a copy that [books] are, by the key of the book, when only their ISBN says so or neither has an
     * author. Such works wait for their book: they came with a copy of what the reader made on another phone. An ISBN
     * says nothing of a work in [taken], which has a book of its own name, nor when two books have it.
     */
    private suspend fun waitingFor(books: List<FoundBook>, taken: Set<Long>): Map<String, Work> {
        val waiting = if (books.isEmpty()) emptyList() else waiting()
        if (waiting.isEmpty()) return emptyMap()
        val byIsbn = waiting.filter { it.isbnKey != null && it.id !in taken }.groupBy { it.isbnKey }
        val byTitle = waiting.filter { it.same == null }.associateBy { it.sortTitle }
        val sameIsbn = books.groupBy { book ->
            byIsbn[isbnKey(book.isbn)]?.singleOrNull { !differInNumber(it.sortTitle, book.title) }?.id
        }.filterValues { same -> same.distinctBy { samenessOf(it.title, it.author) ?: it.key }.size == 1 }
            .flatMap { (id, same) -> same.mapNotNull { book -> id?.let { book.key to it } } }.toMap()
        val found = sameIsbn + books.filter { it.key !in sameIsbn && samenessOf(it.title, it.author) == null }
            .mapNotNull { book -> byTitle[plainText(book.title)]?.let { book.key to it.id } }
        val works = found.values.distinct().chunked(MaxVariables).flatMap { works(it) }.associate {
            it.work.id to
                it.work
        }
        return found.mapValues { works.getValue(it.value) }
    }

    /**
     * Forgets the copies [source] hasn't named since [since]: it was asked for everything, and doesn't have them any
     * more. [keepSaved] keeps those that were downloaded.
     */
    @Transaction
    open suspend fun dropUnseen(source: String, since: Long, keepSaved: Boolean) {
        deleteCopies(source, since, keepSaved)
        dropWorksWithoutCopies()
    }

    /**
     * Forgets a source and the works nothing else has. Those the reader has read, marked, listed or brought a history
     * of stay as [Work.gone]: a source that is removed never takes notes or reading time with it.
     */
    suspend fun removeSource(source: String, keepSaved: Boolean) = dropUnseen(source, Long.MAX_VALUE, keepSaved)

    /** Forgets what was only looked at in a catalogue, unless the reader has done something with it. */
    @Transaction
    open suspend fun dropUntouched(source: String, keys: List<String>) {
        deleteUnsaved(source, keys)
        dropWorksWithoutCopies()
    }

    @Query(
        "DELETE FROM copies WHERE source = :source AND `key` IN (:keys) AND saved IS NULL " +
            "AND id NOT IN (SELECT copy FROM saving) AND work NOT IN (SELECT work FROM readings) " +
            "AND work NOT IN (SELECT work FROM places)"
    )
    protected abstract suspend fun deleteUnsaved(source: String, keys: List<String>)

    private suspend fun dropWorksWithoutCopies() {
        deleteWordsWithoutCopies()
        deleteUntouchedWorksWithoutCopies()
        keepWorksWithoutCopies()
    }

    /** The books with a word starting with each word of [text]; those whose title starts with [text] first. */
    suspend fun search(text: String, limit: Int = 50): List<Work> {
        val start = plainText(text)
        return matchOf(text)?.let { match(it, start, "$start\uFFFF", limit) }.orEmpty()
    }

    /** The library's list; [ShelfQuery] writes the question. */
    fun shelf(query: ShelfQuery.Question): PagingSource<Int, WorkOnShelf> = shelfOf(query.works)

    fun shelfCount(query: ShelfQuery.Question): Flow<Int> = countOf(query.count)

    suspend fun shelfIds(query: ShelfQuery.Question): List<Long> = idsOf(query.ids)

    @Transaction
    @RawQuery(observedEntities = [Work::class, Copy::class, Reading::class, Listed::class])
    protected abstract fun shelfOf(query: RoomRawQuery): PagingSource<Int, WorkOnShelf>

    @RawQuery(observedEntities = [Work::class, Copy::class, Reading::class, Listed::class])
    protected abstract fun countOf(query: RoomRawQuery): Flow<Int>

    @RawQuery
    protected abstract suspend fun idsOf(query: RoomRawQuery): List<Long>

    /** One book alone is no series yet, whatever it says of itself. */
    @Query(
        "SELECT series, works.author, count(finished.work) AS `read`, " +
            "count(*) AS yours FROM works LEFT JOIN finished ON finished.work = works.id " +
            "WHERE gone = 0 AND series IS NOT NULL GROUP BY series, author HAVING count(*) > 1 " +
            "AND (:match IS NULL OR max(works.id IN (SELECT rowid FROM words WHERE words MATCH :match))) " +
            "ORDER BY max(works.openedAt) DESC, series"
    )
    abstract fun series(match: String?): PagingSource<Int, SeriesRow>

    /** The part that stands for a series: the first one not finished, or the first of all. */
    @Query(
        "SELECT works.* FROM works LEFT JOIN finished ON finished.work = works.id WHERE gone = 0 " +
            "AND series = :series AND author = :author " +
            "ORDER BY finished.work IS NOT NULL, seriesNumber IS NULL, seriesNumber, works.id LIMIT 1"
    )
    abstract suspend fun faceOf(series: String, author: String): Work?

    /**
     * From A to Z, and then those that begin with no letter or that nobody knows. They are counted from an index alone,
     * and only those that are shown are looked up.
     */
    @Query(
        "SELECT (SELECT author FROM works WHERE id = one) AS author, books, 0 AS `read` FROM (" +
            "SELECT sortAuthor, min(id) AS one, count(*) AS books FROM works WHERE gone = 0 AND $AuthorStarts " +
            "GROUP BY sortAuthor) ORDER BY sortAuthor < 'a', sortAuthor = '', sortAuthor"
    )
    abstract fun authors(start: String): PagingSource<Int, AuthorRow>

    /** Those the reader has read, the most read first. */
    @Query(
        "SELECT min(author) AS author, count(*) AS books, count(finished.work) AS `read` " +
            "FROM works LEFT JOIN finished ON finished.work = works.id WHERE gone = 0 AND $AuthorStarts " +
            "AND sortAuthor IN (SELECT sortAuthor FROM finished JOIN works ON works.id = finished.work " +
            "WHERE gone = 0 AND sortAuthor != '') " +
            "GROUP BY sortAuthor ORDER BY count(finished.work) DESC, sortAuthor LIMIT :limit"
    )
    abstract fun authorsRead(start: String, limit: Int): Flow<List<AuthorRow>>

    @Transaction
    @Query(
        "SELECT * FROM works WHERE gone = 0 AND series = :name AND author = :author ORDER BY seriesNumber, sortTitle"
    )
    abstract fun inSeries(name: String, author: String): Flow<List<WorkOnShelf>>

    @Transaction
    @Query("SELECT * FROM works WHERE gone = 0 AND sortAuthor = :sortAuthor ORDER BY sortTitle")
    abstract fun ofAuthor(sortAuthor: String): Flow<List<WorkOnShelf>>

    @Query(
        "SELECT work FROM readings JOIN works ON works.id = work WHERE gone = 0 AND finishedAt IS NULL " +
            "AND fraction > 0 AND (NOT :saved OR work IN (SELECT work FROM copies WHERE saved IS NOT NULL)) " +
            "ORDER BY readings.openedAt DESC LIMIT 1"
    )
    abstract fun lastOpened(saved: Boolean): Flow<Long?>

    /** How many copies a source has of each format, the most first. */
    @Query("SELECT format, count(*) AS count FROM copies WHERE source = :source GROUP BY format ORDER BY count DESC")
    abstract fun formats(source: String): Flow<List<FormatCount>>

    /** Which of these pictures a work still shows. */
    @Query("SELECT DISTINCT cover FROM works WHERE cover IN (:covers)")
    abstract suspend fun shownOf(covers: List<String>): List<String>

    /** The languages of the books, the one with most of them first. */
    @Query(
        "SELECT language FROM works WHERE gone = 0 AND language IS NOT NULL GROUP BY language ORDER BY count(*) DESC"
    )
    abstract fun languages(): Flow<List<String>>

    /** What was opened last among the books one can listen to, for a car. */
    @Query(
        "SELECT * FROM works WHERE gone = 0 AND id IN (SELECT work FROM copies WHERE format IN (:formats)) " +
            "ORDER BY openedAt IS NULL, openedAt DESC, sortTitle LIMIT :limit OFFSET :from"
    )
    abstract suspend fun audio(from: Int, limit: Int, formats: Set<String> = AudioFormats): List<Work>

    @Query("SELECT cover FROM works WHERE id = :work")
    abstract suspend fun cover(work: Long): String?

    @Query("UPDATE works SET openedAt = :now WHERE id = :work")
    abstract suspend fun setOpened(work: Long, now: Long)

    /** [at] is null while some who know more of it haven't answered. */
    @Query(
        "UPDATE works SET score = :score, ratings = :ratings, worth = $WorthOfAsked, " +
            "scoredAt = coalesce(:at, scoredAt) WHERE id = :work"
    )
    abstract suspend fun setScore(work: Long, score: Double?, ratings: Int, at: Long? = null)

    @Transaction
    open suspend fun setScores(scores: List<Scored>) =
        scores.forEach { setScore(it.work, it.score, it.ratings, it.at) }

    @Query(
        "UPDATE works SET score = :score, ratings = :ratings, worth = $WorthOfAsked " +
            "WHERE id = :work AND score IS :was AND ratings = :ratingsWere"
    )
    protected abstract suspend fun changeScore(work: Long, was: Double?, ratingsWere: Int, score: Double, ratings: Int)

    /** Not over what came in the meantime. */
    suspend fun setNewScores(scores: List<NewScore>) {
        if (scores.isNotEmpty()) changeScores(scores)
    }

    @Transaction
    protected open suspend fun changeScores(scores: List<NewScore>) = scores.forEach { (work, score, ratings) ->
        changeScore(work.id, work.score, work.ratings, score, ratings)
    }

    /** Others are asked from now on, who may know what those before didn't. */
    @Query("UPDATE works SET scoredAt = NULL WHERE scoredAt IS NOT NULL")
    abstract suspend fun forgetWhenScored()

    /** The reader wants no ratings any more. */
    @Query(
        "UPDATE works SET score = NULL, ratings = 0, worth = NULL, scoredAt = NULL " +
            "WHERE score IS NOT NULL OR scoredAt IS NOT NULL"
    )
    abstract suspend fun forgetScores()

    /** The newest book nobody was asked about yet, of those that came before the one with the number [before]. */
    @Query("SELECT * FROM works WHERE gone = 0 AND scoredAt IS NULL AND id < :before ORDER BY id DESC LIMIT 1")
    abstract suspend fun unscored(before: Long): Work?

    /** The names of the books after [after], for asking about all of them, a part at a time. */
    @Query(
        "SELECT id, title, author, isbn, language, score, ratings FROM works " +
            "WHERE gone = 0 AND id > :after ORDER BY id LIMIT :limit"
    )
    abstract suspend fun names(after: Long, limit: Int): List<WorkName>

    @Query("SELECT * FROM works WHERE id = :work")
    abstract fun work(work: Long): Flow<Work?>

    @Query("SELECT * FROM copies WHERE work = :work ORDER BY id")
    abstract fun copiesNow(work: Long): Flow<List<Copy>>

    @Query("UPDATE copies SET saved = :saved WHERE id = :copy")
    abstract suspend fun setSaved(copy: Long, saved: String?)

    @Query("SELECT * FROM copies WHERE work = :work")
    abstract suspend fun copies(work: Long): List<Copy>

    /** The copies of many works. */
    suspend fun copiesOfAll(works: List<Long>): List<Copy> = works.chunked(MaxVariables).flatMap { copiesIn(it) }

    @Query("SELECT * FROM copies WHERE work IN (:works)")
    protected abstract suspend fun copiesIn(works: List<Long>): List<Copy>
    @Query("SELECT * FROM copies WHERE id = :copy")
    abstract suspend fun copy(copy: Long): Copy?

    @Query("SELECT * FROM copies WHERE saved = :address LIMIT 1")
    abstract fun copyAt(address: String): Flow<Copy?>

    /** The copies of what a source calls [key]. */
    @Query("SELECT * FROM copies WHERE source = :source AND `key` = :key")
    abstract suspend fun copiesNamed(source: String, key: String): List<Copy>

    /** What is on the phone of [sources], the largest first. */
    @Transaction
    @Query("SELECT * FROM copies WHERE saved IS NOT NULL AND source IN (:sources) ORDER BY bytes DESC, id")
    abstract fun savedFrom(sources: List<String>): Flow<List<CopyOfWork>>

    /** What is on its way to the phone, in the order it was asked for. */
    @Transaction
    @Query("SELECT copies.* FROM saving JOIN copies ON copies.id = saving.copy ORDER BY saving.askedAt, copies.id")
    abstract fun beingSaved(): Flow<List<CopyOfWork>>

    /** On the phone, and the reader is done with it. */
    @Query(
        "SELECT copies.id AS copy, readings.finishedAt AS at " +
            "FROM copies JOIN readings ON readings.work = copies.work " +
            "WHERE saved IS NOT NULL AND readings.finishedAt IS NOT NULL"
    )
    abstract fun savedAndFinished(): Flow<List<FinishedCopy>>

    @Query("SELECT count(*) FROM works WHERE gone = 0")
    abstract suspend fun count(): Int

    @Insert
    protected abstract suspend fun insertWorks(works: List<Work>): List<Long>

    @Update
    protected abstract suspend fun updateWorks(works: List<Work>)

    @Upsert
    protected abstract suspend fun upsertCopies(copies: List<Copy>)

    @Query("DELETE FROM words WHERE rowid IN (:works)")
    protected abstract suspend fun deleteWords(works: List<Long>)

    @Insert
    internal abstract suspend fun insertWords(words: List<Words>)

    @Query("SELECT * FROM copies WHERE source = :source AND `key` IN (:keys)")
    protected abstract suspend fun copiesOf(source: String, keys: List<String>): List<Copy>

    @Transaction
    @Query("SELECT * FROM works WHERE id IN (:ids)")
    protected abstract suspend fun works(ids: List<Long>): List<WorkOnShelf>

    @Query("SELECT * FROM works WHERE same IN (:names)")
    protected abstract suspend fun sameAs(names: List<String>): List<Work>

    @Query("SELECT id, isbnKey, sortTitle, same FROM works WHERE gone = 1")
    internal abstract suspend fun waiting(): List<Waiting>

    @Query(Search)
    protected abstract suspend fun match(match: String, start: String, end: String, limit: Int): List<Work>

    @Query("UPDATE copies SET seenAt = :now WHERE source = :source AND `key` IN (:keys)")
    protected abstract suspend fun setSeen(source: String, keys: List<String>, now: Long)

    @Query("DELETE FROM copies WHERE source = :source AND seenAt < :since AND (saved IS NULL OR NOT :keepSaved)")
    protected abstract suspend fun deleteCopies(source: String, since: Long, keepSaved: Boolean)

    /** They belong to a source that isn't there any more. */
    @Query("UPDATE copies SET source = source || ' ' || id WHERE id IN (:copies) AND saved IS NOT NULL")
    protected abstract suspend fun leaveSaved(copies: List<Long>)

    @Query("DELETE FROM copies WHERE id IN (:copies) AND saved IS NULL")
    protected abstract suspend fun deleteUnsaved(copies: List<Long>)

    @Query("DELETE FROM words WHERE rowid NOT IN (SELECT work FROM copies)")
    protected abstract suspend fun deleteWordsWithoutCopies()

    @Query(
        "DELETE FROM works WHERE id NOT IN (SELECT work FROM copies) AND id NOT IN (SELECT work FROM readings) " +
            "AND id NOT IN (SELECT work FROM marks) AND id NOT IN (SELECT work FROM sittings) " +
            "AND id NOT IN (SELECT work FROM listed WHERE work IS NOT NULL) " +
            "AND id NOT IN (SELECT work FROM past WHERE work IS NOT NULL) " +
            "AND id NOT IN (SELECT gaveTo FROM past WHERE gaveTo IS NOT NULL)"
    )
    protected abstract suspend fun deleteUntouchedWorksWithoutCopies()

    @Query("UPDATE works SET gone = 1 WHERE id NOT IN (SELECT work FROM copies)")
    protected abstract suspend fun keepWorksWithoutCopies()

    internal companion object {
        /** SQLite takes at most 32,766 in one question. */
        private const val MaxVariables = 10_000

        private const val AuthorStarts =
            "(:start = '' OR sortAuthor LIKE :start || '%' OR sortAuthor LIKE '% ' || :start || '%')"

        // Apart, so that a test can ask SQLite whether it answers them from an index.
        const val Search =
            "SELECT works.* FROM words JOIN works ON works.id = words.rowid WHERE words MATCH :match " +
                "ORDER BY sortTitle >= :start AND sortTitle < :end DESC, sortTitle LIMIT :limit"
    }
}
