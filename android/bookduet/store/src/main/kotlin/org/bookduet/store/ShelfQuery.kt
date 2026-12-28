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

data class SeriesRow(val series: String, val author: String, val read: Int, val yours: Int)

/** [read] is how many of the [books] the reader has finished. */
data class AuthorRow(val author: String, val books: Int, val read: Int = 0)

/**
 * Writes the question for the library's list. Its parts are put together here, because every switch the reader can set
 * would double the questions written out by hand. Only words of this file go into the SQL; the reader's are bound.
 */
object ShelfQuery {
    enum class Order(internal val sql: String) {
        Opened("works.openedAt DESC, works.sortTitle, works.id"),
        Title("works.sortTitle, works.id"),
        Author("works.sortAuthor, works.sortTitle, works.id"),
        /** A high score and many ratings together: see [worthOf]. */
        Score("works.worth DESC, works.id"),
        Highest("works.score DESC, works.ratings DESC, works.id"),
        Added("works.addedAt DESC, works.id DESC"),

        /** For a search that finds no more than a few thousand: what is called just that, then what begins with it. */
        Closest("works.called = ? DESC, works.sortTitle LIKE ? || '%' DESC, works.sortTitle, works.id")
    }

    /** The same choice of books, asked for in three ways. */
    class Question internal constructor(
        internal val works: RoomRawQuery,
        internal val count: RoomRawQuery,
        internal val ids: RoomRawQuery
    )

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
        list: Long? = null,
        author: String? = null,
        genres: Set<String> = emptySet(),
        languages: Set<String> = emptySet(),
        ratings: IntRange? = null,
        rated: Double? = null
    ): Question {
        val bound = mutableListOf<Any>()
        val where = mutableListOf("works.gone = 0")
        matchOf(text)?.let {
            where += "works.id IN (SELECT rowid FROM words WHERE words MATCH ?)"
            bound += it
        }
        if (author != null) {
            where += "works.sortAuthor = ?"
            bound += plainText(author)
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
        if (genres.isNotEmpty()) {
            where += genres.joinToString(" OR ", "(", ")") {
                "char(10) || works.genres || char(10) LIKE '%' || char(10) || ? || char(10) || '%'"
            }
            bound.addAll(genres)
        }
        if (languages.isNotEmpty()) {
            where += "(works.language IS NULL OR works.language IN (${languages.joinToString { "?" }}))"
            bound.addAll(languages)
        }
        if (ratings != null) where += "works.ratings BETWEEN ${ratings.first} AND ${ratings.last}"
        if (rated != null) where += "works.score >= ${rated - Rounded}"
        val from = "FROM works LEFT JOIN readings ON readings.work = works.id WHERE ${where.joinToString(" AND ")}"
        val (sorted, asked) = sorting(order, text)
        return Question(
            question("SELECT works.* $from ORDER BY ${sorted.sql}", bound + asked),
            question("SELECT count(*) $from", bound),
            question("SELECT works.id $from", bound)
        )
    }

    /** The order, and what is bound in it. Nothing is close to no search. */
    private fun sorting(order: Order, text: String): Pair<Order, List<Any>> = when {
        order != Order.Closest -> order to emptyList()
        matchOf(text) == null -> Order.Title to emptyList()
        else -> order to listOf(calledOf(text), plainText(text))
    }

    /** What a name must be like to start one of its words with [text]. */
    fun startOf(text: String): String = plainText(text)

    /** What the index of words is asked to find the books with [text]. Null when there is nothing to look for. */
    fun wordsOf(text: String): String? = matchOf(text)

    private fun question(sql: String, bound: List<Any>) = RoomRawQuery(sql) { statement ->
        bound.forEachIndexed { index, value ->
            if (value is Long) statement.bindLong(index + 1, value) else statement.bindText(index + 1, value.toString())
        }
    }
}

/** Under a cover 4.25 is "4.3", so it counts as rated 4.3. */
private const val Rounded = 0.05
