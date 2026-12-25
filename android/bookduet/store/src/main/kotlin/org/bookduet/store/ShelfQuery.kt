package org.bookduet.store

import androidx.room.Embedded
import androidx.room.Relation
import androidx.room.RoomRawQuery

/** A work with what a list shows of it. */
data class WorkOnShelf(
    @Embedded val work: Work,
    @Relation(parentColumn = "id", entityColumn = "work") val copies: List<Copy>,
    @Relation(parentColumn = "id", entityColumn = "work") val reading: Reading?
)

/** [oldest] is the work that was added first: its cover stands for the series. */
data class SeriesRow(val series: String, val author: String, val oldest: Long, val read: Int, val yours: Int)

data class AuthorRow(val author: String, val books: Int)

/**
 * Writes the question for the library's list. Its parts are put together here, because every switch the reader can set
 * would double the questions written out by hand. Only words of this file go into the SQL; the reader's are bound.
 */
object ShelfQuery {
    enum class Order(internal val sql: String) {
        Opened("works.openedAt DESC, works.sortTitle, works.id"),
        Title("works.sortTitle, works.id"),
        Author("works.sortAuthor, works.sortTitle, works.id"),
        Score("works.score DESC, works.ratings DESC, works.id"),
        Added("works.addedAt DESC, works.id DESC")
    }

    enum class State(internal val sql: String) {
        Unread("(readings.finishedAt IS NULL AND coalesce(readings.fraction, 0) = 0)"),
        Finished("readings.finishedAt IS NOT NULL")
    }

    @Suppress("LongParameterList")
    fun of(
        order: Order,
        text: String = "",
        saved: Boolean = false,
        audio: Boolean = false,
        states: List<State> = emptyList(),
        notMyTaste: Boolean = false,
        sources: Set<String> = emptySet(),
        list: Long? = null
    ): Pair<RoomRawQuery, RoomRawQuery> {
        val bound = mutableListOf<Any>()
        val where = mutableListOf("works.gone = 0")
        matchOf(text)?.let {
            where += "works.id IN (SELECT rowid FROM words WHERE words MATCH ?)"
            bound += it
        }
        if (saved) where += "works.id IN (SELECT work FROM copies WHERE saved IS NOT NULL)"
        if (audio) {
            where += "works.id IN (SELECT work FROM copies WHERE format IN (${AudioFormats.joinToString { "'$it'" }}))"
        }
        if (states.isNotEmpty()) where += states.joinToString(" OR ", "(", ")") { it.sql }
        if (notMyTaste) where += "readings.notMyTaste = 1"
        if (sources.isNotEmpty()) {
            where += "works.id IN (SELECT work FROM copies WHERE source IN (${sources.joinToString { "?" }}))"
            bound.addAll(sources)
        }
        if (list != null) {
            where += "works.id IN (SELECT work FROM listed WHERE list = ?)"
            bound += list
        }
        val from = "FROM works LEFT JOIN readings ON readings.work = works.id WHERE ${where.joinToString(" AND ")}"
        return question("SELECT works.* $from ORDER BY ${order.sql}", bound) to
            question("SELECT count(*) $from", bound)
    }

    /** What a name must be like to start one of its words with [text]. */
    fun startOf(text: String): String = plainText(text)

    private fun question(sql: String, bound: List<Any>) = RoomRawQuery(sql) { statement ->
        bound.forEachIndexed { index, value ->
            if (value is Long) statement.bindLong(index + 1, value) else statement.bindText(index + 1, value.toString())
        }
    }
}
