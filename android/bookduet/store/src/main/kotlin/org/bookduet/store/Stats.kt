package org.bookduet.store

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Time spent, in milliseconds, by eye and by ear. */
interface Spent {
    val read: Long
    val heard: Long
    val millis: Long get() = read + heard
}

data class TimeSpent(override val read: Long, override val heard: Long) : Spent

/** One day of the reader's, counted from 1 January 1970 as `LocalDate.toEpochDay` does. */
data class DayTime(
    val day: Long,
    override val read: Long,
    override val heard: Long,
    /** The first and the last moment of reading, in milliseconds since 1970. */
    val firstAt: Long,
    val lastAt: Long
) : Spent

data class BookTime(
    val work: Long,
    val title: String,
    val cover: String?,
    override val read: Long,
    override val heard: Long,
    val firstAt: Long,
    val lastAt: Long,
    val finishedAt: Long?
) : Spent

data class GenreTime(val genre: String?, val millis: Long)

data class AuthorTime(val author: String, val books: Int, val millis: Long)

data class PagesRead(val pages: Int, val millis: Long)

/** A finished book, and all the time spent with it in the app. */
data class FinishedBook(
    val work: Long,
    val title: String,
    val author: String,
    val series: String?,
    val language: String?,
    val cover: String?,
    val finishedAt: Long,
    /** As in [Reading.finishedOffset]. */
    val finishedOffset: Int,
    val stars: Int?,
    val millis: Long
) {
    val finishedOn: LocalDate get() = dayOf(finishedAt, finishedOffset)
}

data class RatedBook(val work: Long, val title: String, val cover: String?)

/** How many books of a series are in the library. */
data class SeriesSize(val series: String, val author: String, val yours: Int)

data class MarkInBook(@Embedded val mark: Mark, val title: String, val author: String)

/**
 * Sums of the reader's time. Days are the reader's own: a sitting keeps how far its clock was ahead, and one that goes
 * past midnight counts for both days. [from] and [to] are days, both included.
 */
@Dao
@Suppress("TooManyFunctions") // One function per question to the database.
interface Stats {
    @Query("$Parts SELECT day, $ReadAndHeard, min(startedAt) AS firstAt, max(endedAt) AS lastAt $OfDays GROUP BY day")
    fun days(from: Long = 0, to: Long = LastDay): Flow<List<DayTime>>

    @Query(
        "$Parts SELECT works.id AS work, title, cover, $ReadAndHeard, min(parts.startedAt) AS firstAt, " +
            "max(endedAt) AS lastAt, finishedAt FROM parts JOIN works ON works.id = parts.work " +
            "LEFT JOIN readings ON readings.work = works.id WHERE day BETWEEN :from AND :to " +
            "GROUP BY works.id ORDER BY lastAt DESC"
    )
    fun books(from: Long, to: Long): Flow<List<BookTime>>

    @Query("$Parts SELECT $ReadAndHeard $OfDays AND work = :work")
    fun ofBook(work: Long, from: Long = 0, to: Long = LastDay): Flow<TimeSpent>

    /** As [ofBook], without what a history brought. */
    @Query("$Parts SELECT $ReadAndHeard $OfDays AND work = :work AND here")
    fun hereInBook(work: Long, from: Long = 0, to: Long = LastDay): Flow<TimeSpent>

    /** By the first genre of each book, so that no time counts twice. */
    @Query(
        "$Parts SELECT nullif(trim(substr(genres, 1, instr(genres || char(10), char(10)) - 1)), '') AS genre, " +
            "sum(millis) AS millis FROM parts JOIN works ON works.id = parts.work WHERE day BETWEEN :from AND :to " +
            "GROUP BY genre COLLATE NOCASE ORDER BY 2 DESC"
    )
    fun genres(from: Long, to: Long): Flow<List<GenreTime>>

    @Query(
        "SELECT author, count(DISTINCT works.id) AS books, sum(millis) AS millis FROM sittings " +
            "JOIN works ON works.id = sittings.work WHERE author != '' GROUP BY sortAuthor ORDER BY 3 DESC LIMIT :limit"
    )
    fun authors(limit: Int): Flow<List<AuthorTime>>

    /** Only what was read here: a history says nothing of pages. */
    @Query(
        "$Parts SELECT coalesce(sum(pages), 0) AS pages, coalesce(sum(millis), 0) AS millis $OfDays " +
            "AND kind = 'Text' AND here"
    )
    fun pages(from: Long, to: Long): Flow<PagesRead>

    /** The book read last here that isn't finished, or else the book read last. */
    @Query(
        "SELECT sittings.work FROM sittings LEFT JOIN readings ON readings.work = sittings.work " +
            "ORDER BY finishedAt IS NOT NULL OR sittings.id LIKE '$OfPast%', sittings.startedAt DESC LIMIT 1"
    )
    fun lastRead(): Flow<Long?>

    /** The first day with [least] milliseconds of reading between midnight and [until], also in milliseconds. */
    @Query("$Parts SELECT min(day) $OfDays AND timeOfDay < :until AND millis >= :least")
    fun firstNight(from: Long, to: Long, until: Long, least: Long): Flow<Long?>

    @Query(
        "SELECT works.id AS work, title, author, series, language, cover, finishedAt, finishedOffset, stars, " +
            "(SELECT coalesce(sum(millis), 0) FROM sittings WHERE sittings.work = works.id) AS millis " +
            "FROM readings JOIN works ON works.id = readings.work WHERE finishedAt IS NOT NULL ORDER BY finishedAt DESC"
    )
    fun finished(): Flow<List<FinishedBook>>

    /** The first condition only lets the index leave out most of the other days. */
    @Query(
        "SELECT count(*) FROM readings WHERE finishedAt BETWEEN (:from - 2) * 86400000 AND (:to + 2) * 86400000 " +
            "AND (finishedAt + finishedOffset) / 86400000 BETWEEN :from AND :to"
    )
    fun finishedCount(from: Long, to: Long): Flow<Int>

    /** The books opened between two moments that the reader gave the most stars. */
    @Query(
        "SELECT works.id AS work, title, cover FROM readings JOIN works ON works.id = readings.work " +
            "WHERE stars >= :least AND coalesce(readings.openedAt, finishedAt) >= :from " +
            "AND coalesce(readings.openedAt, finishedAt) < :to ORDER BY stars DESC, readings.openedAt DESC LIMIT :limit"
    )
    fun bestRated(from: Long, to: Long, least: Int, limit: Int): Flow<List<RatedBook>>

    /**
     * What was read and then removed is still a book of the series. Of a series that is only in a history nobody knows
     * how many books it has.
     */
    @Query(
        "SELECT series, author, count(*) AS yours FROM works WHERE " +
            "(gone = 0 OR id IN (SELECT work FROM readings WHERE finishedAt IS NOT NULL)) AND series IN " +
            "(SELECT series FROM works JOIN readings ON readings.work = works.id WHERE finishedAt IS NOT NULL) " +
            "GROUP BY series, author " +
            "HAVING sum(gone = 0 OR id NOT IN (SELECT gaveTo FROM past WHERE gaveTo IS NOT NULL)) > 0"
    )
    fun seriesFinishedIn(): Flow<List<SeriesSize>>

    /** Comes again whenever something was read or finished, and costs next to nothing. The number means nothing. */
    @Query("SELECT (SELECT max(startedAt) FROM sittings) + (SELECT max(finishedAt) FROM readings)")
    fun changes(): Flow<Long?>

    /** Every note, highlight and bookmark, those of the book marked last first. */
    @Query(
        "SELECT marks.*, title, author FROM marks JOIN works ON works.id = marks.work " +
            "JOIN (SELECT work AS marked, max(madeAt) AS lastAt FROM marks WHERE deleted = 0 GROUP BY work) " +
            "ON marked = marks.work WHERE deleted = 0 ORDER BY lastAt DESC, marks.work, inAudio, fraction"
    )
    fun marks(): Flow<List<MarkInBook>>

    @Query("SELECT count(*) FROM marks WHERE deleted = 0")
    fun markCount(): Flow<Int>

    @Query("SELECT coalesce(sum(bytes), 0) FROM copies WHERE saved IS NOT NULL")
    fun savedBytes(): Flow<Long>
}

private const val LastDay = 1_000_000L
private const val ReadAndHeard = "coalesce(sum(CASE kind WHEN 'Text' THEN millis END), 0) AS read, " +
    "coalesce(sum(CASE kind WHEN 'Audio' THEN millis END), 0) AS heard"
private const val OfDays = "FROM parts WHERE day BETWEEN :from AND :to"

/**
 * `parts`: the sittings, those past midnight cut in two there. The time is shared out by the clock, since a sitting
 * doesn't say when its pauses were. The first condition only lets the index leave out most of the other days.
 */
private const val Parts = "WITH whole AS (SELECT work, kind, pages, millis, startedAt, endedAt, " +
    "id NOT LIKE '$OfPast%' AS here, " +
    "(startedAt + utcOffset) / 86400000 AS day, (startedAt + utcOffset) % 86400000 AS timeOfDay, " +
    "((startedAt + utcOffset) / 86400000 + 1) * 86400000 - utcOffset AS midnight FROM sittings " +
    "WHERE startedAt BETWEEN (:from - 2) * 86400000 AND (:to + 2) * 86400000 AND millis > 0), " +
    "parts AS (SELECT work, kind, here, pages, day, timeOfDay, startedAt, min(endedAt, midnight) AS endedAt, " +
    "CASE WHEN endedAt <= midnight THEN millis " +
    "ELSE millis * (midnight - startedAt) / (endedAt - startedAt) END AS millis FROM whole UNION ALL " +
    "SELECT work, kind, here, 0, day + 1, 0, midnight, endedAt, " +
    "millis - millis * (midnight - startedAt) / (endedAt - startedAt) FROM whole WHERE endedAt > midnight) "
