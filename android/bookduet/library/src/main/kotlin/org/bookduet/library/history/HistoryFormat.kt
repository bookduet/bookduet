package org.bookduet.library.history

import androidx.annotation.StringRes
import java.io.InputStream
import java.time.LocalDate

/**
 * One way a reading history can come in: one in each folder of `history/`, added to the app's set by itself with
 * `@ContributesIntoSet`. Nothing outside its folder names it. What it can't do stays null.
 */
interface HistoryFormat {
    /** Never changes: it is in the phone's database. */
    val id: String

    /** Where the history is from, as shown: "Kindle". */
    @get:StringRes val name: Int

    /** Whether a book in it that was never opened was bought. Other histories have lists of wishes instead. */
    val buys: Boolean get() = false

    /**
     * The books in [file], or null when it is something else: every format is asked about every file. Throws a
     * [HistoryProblem] when it is this format's, but can't be read.
     */
    fun read(file: HistoryFile): List<FoundPast>? = null

    val table: AnyTable? get() = null
    val site: ProfileSite? get() = null
    val account: Account? get() = null
}

/** A file the reader chose. Each look at it reads it from the start: it may be too large to keep. */
class HistoryFile(val name: String, val open: () -> InputStream)

/** One book as a history has it, before the phone knows which it is. */
data class FoundPast(
    val title: String,
    val author: String,
    val isbn: String? = null,
    val series: String? = null,
    val startedOn: LocalDate? = null,
    val finishedOn: LocalDate? = null,
    /** Also when nobody wrote down the day. */
    val finished: Boolean = finishedOn != null,
    val opened: Boolean = finished,
    /** Out of 5. */
    val stars: Double? = null,
    val minutes: Int? = null,
    /** Shelves, tags and other words for it, in any language: they tell a children's book. */
    val kinds: List<String> = emptyList(),
    /** What it is for sure, the most telling first. */
    val genres: List<String> = emptyList(),
    val notes: List<FoundNote> = emptyList(),
    /** When it was read and heard, for the statistics. No moment is in two of them. */
    val sittings: List<FoundSitting> = emptyList()
)

/** A stretch of reading or listening. Moments are in milliseconds since 1970, and [millis] is without the pauses. */
data class FoundSitting(val startedAt: Long, val endedAt: Long, val millis: Long, val heard: Boolean = false)

data class FoundNote(val text: String?, val note: String?, val on: LocalDate?)

/** Takes a table of any making, when the reader says which column is what. */
interface AnyTable {
    /** Null when the file isn't a table with at least one row. */
    fun look(file: HistoryFile): TableLook?

    fun read(file: HistoryFile, columns: Columns): List<FoundPast>
}

/** A table as it was found: the names of its columns, and our guess of what they are. */
data class TableLook(
    val columns: List<String>,
    val rows: Int,
    val first: List<String>,
    val guess: Columns,
    /** The columns with only numbers, and the scales these can be on, the likelier first. */
    val scales: Map<Int, List<Int>>,
    /** The columns with dates that can be read in two orders. */
    val eitherOrder: Set<Int>
)

/** Which column is what, by its number. Null for what the table doesn't have. */
data class Columns(
    val title: Int?,
    val author: Int? = null,
    val stars: Int? = null,
    /** What the best rating is. */
    val outOf: Int = 5,
    val finished: Int? = null,
    /** Whether 3/5 is the third of May. */
    val dayFirst: Boolean = true,
    val isbn: Int? = null
)

/** A site where readers show their shelves to everyone. */
interface ProfileSite {
    /** Whether the site lets apps read its profiles. When not, [about] says so, and the reader chooses a file. */
    val open: Boolean

    /** What to know before: how it is read, or why it isn't. */
    @get:StringRes val about: Int

    /** Finds a reader by name or by the address of their page. Null when there is none. */
    suspend fun find(name: String): Profile?

    /** Their books, telling how many it has so far. */
    suspend fun read(profile: Profile, soFar: (Int) -> Unit): List<FoundPast>

    data class Profile(val id: String, val name: String, val rated: Int)
}

/** Why a history can't be read, in the ways the reader can do something about. */
sealed class HistoryProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotAHistory : HistoryProblem("nothing here knows this file")

    class Empty : HistoryProblem("no books in it")

    class Damaged(cause: Throwable) : HistoryProblem("can't be read to the end", cause)

    /** Far more than a lifetime of reading: made to harm, or not a history at all. */
    class TooLarge : HistoryProblem("too large")
}
