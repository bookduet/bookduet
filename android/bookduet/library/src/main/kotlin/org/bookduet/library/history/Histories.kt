package org.bookduet.library.history

import android.content.Context
import dev.zacsweers.metro.Inject
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastNote

/** What a chosen file turned out to be. */
sealed interface Came {
    /** Histories to look through: more than one when Amazon put Kindle and Audible in the same file. */
    data class Books(val imports: List<Long>) : Came

    /** A table of which the reader has to say what is in it. */
    data class Table(val import: Long) : Came
}

/** Brings reading histories into the phone's database, and takes them out again. */
@Inject
@Suppress("TooManyFunctions") // What one can do with a history, and what a book of it becomes.
class Histories(
    val formats: Set<HistoryFormat>,
    private val imports: Imports,
    private val books: PastBooks,
    private val context: Context,
    private val clock: Clock
) {
    private val own = OwnBooks(books)
    private val gifts = Gifts(books, clock)
    private val waiting = WaitingTables(formats, imports, books, File(context.filesDir, "history"), clock)

    /** As [HistoryFormat.buys]. A library of one's own has only books one has. */
    fun buys(format: String): Boolean = format == SourceHistory.Format || formats.any { it.id == format && it.buys }

    /** Reads [file], whatever it is. Throws a [HistoryProblem]. */
    suspend fun open(file: HistoryFile): Came = withContext(Dispatchers.IO) {
        val read = readSafely { formats.mapNotNull { format -> format.read(file)?.let { format to it } } }
        val full = read.filter { (_, found) -> found.isNotEmpty() }
        when {
            full.isNotEmpty() ->
                Came.Books(full.sortedByDescending { it.second.size }.map { (format, found) -> bring(format, found) })
            read.isNotEmpty() -> throw HistoryProblem.Empty()
            else -> Came.Table(waiting.keep(file))
        }
    }

    suspend fun bring(format: HistoryFormat, found: List<FoundPast>): Long =
        bring(format.id, context.getString(format.name), found)

    /** Adds [found], or brings the same history up to date when it was brought before. The reader's choices stay. */
    suspend fun bring(format: String, from: String, found: List<FoundPast>): Long = withContext(Dispatchers.Default) {
        val named = found.filter { it.title.isNotBlank() }
        if (named.isEmpty()) throw HistoryProblem.Empty()
        if (named.size > Limits.Books) throw HistoryProblem.TooLarge()
        val new = named.map { it.toPast() }.groupingBy { it.same }.reduce { _, one, other -> one.with(other) }
        val before = sameBefore(format, new.keys)
        val import = before?.id ?: imports.start(Import(format = format, from = from, at = clock.millis()))
        if (before != null) imports.update(before.copy(at = clock.millis(), from = from))
        val known = books.all(import).associateBy { it.same }
        books.keep(
            new.values.map { known[it.same]?.updatedTo(it) ?: it.copy(import = import, counts = it.countsAtFirst()) }
        )
        own.match(import)
        leaveOutChildrens(import, known.keys)
        keepNotes(import, named)
        import
    }

    /** What the reader left in counts from now on, and tells their own books when they finished them. */
    suspend fun use(import: Long) = withContext(Dispatchers.IO) {
        books.brought(import).first()?.let { imports.update(it.copy(done = true)) }
        gifts.renew(import)
        books.moveNotes(import)
    }

    suspend fun remove(import: Long) = withContext(Dispatchers.IO) {
        val free = gifts.takeBack(import)
        books.deleteMarks(import)
        waiting.forget(import)
        imports.delete(import)
        // Another history may know the same books, and gave nothing because this one had.
        imports.all().first().filter { it.done && it.format != Import.Liked }.forEach { gifts.give(it.id, free) }
    }

    /** The table of [import], to ask which column is what. Null when it was read already. */
    suspend fun table(import: Long): Pair<String, TableLook>? = withContext(Dispatchers.IO) {
        waiting.of(import)?.let { (file, format) -> readSafely { format.table?.look(file) }?.let { file.name to it } }
    }

    suspend fun readTable(import: Long, columns: Columns): Long = withContext(Dispatchers.IO) {
        val (file, format) = waiting.of(import) ?: return@withContext import
        val found = readSafely { format.table?.read(file, columns) }.orEmpty()
        bring(format.id, file.name, found).also {
            waiting.forget(import)
            imports.delete(import)
        }
    }

    /** An earlier import of the same history: a newer file has most of the older one's books. */
    private suspend fun sameBefore(format: String, new: Set<String>): Import? =
        imports.all().first().filter { it.format == format }.find { import ->
            val old = books.all(import.id).map { it.same }
            old.isNotEmpty() && old.count { it in new } * 2 >= minOf(old.size, new.size)
        }

    /** A guess from the genres of the reader's own copies, for the books that weren't here before. */
    private suspend fun leaveOutChildrens(import: Long, known: Set<String>) {
        val childrens = books.ownWithGenres(import)
            .filter { looksForChildren(it.author, it.genres.orEmpty().lines()) }.map { it.id }.toSet()
        books.change(
            books.all(import).filter { it.work in childrens && it.same !in known && !it.forChildren }
                .map { it.copy(forChildren = true, counts = false) }
        )
    }

    /** Notes go to the reader's own books as soon as these are known: they are theirs whatever counts as taste. */
    private suspend fun keepNotes(import: Long, found: List<FoundPast>) {
        books.addNotes(
            found.filter { it.notes.isNotEmpty() }.flatMap { book ->
                val same = book.toPast().same
                book.notes.map { it.toPastNote(import, same) }
            }
        )
        books.moveNotes(import)
    }

    private fun FoundPast.toPast() = Past(
        import = 0,
        title = title.trim().take(Limits.Letters),
        author = author.trim().take(Limits.Letters),
        isbn = isbn,
        series = series?.take(Limits.Letters),
        startedAt = startedOn?.toMillis(),
        finishedAt = finishedOn?.toMillis(),
        finished = finished || finishedOn != null,
        opened = opened || finished || startedOn != null,
        stars = stars,
        minutes = minutes,
        forChildren = looksForChildren(author, kinds)
    )

    private fun FoundNote.toPastNote(import: Long, same: String) = PastNote(
        import = import,
        id = "${UUID.nameUUIDFromBytes("$same $text $note".toByteArray())}",
        same = same,
        text = text,
        note = note,
        madeAt = on?.toMillis() ?: clock.millis()
    )

    /** Noon, so that it is the same day wherever the reader goes. Null for a day that is yet to come. */
    private fun LocalDate.toMillis(): Long? = atTime(LocalTime.NOON).atZone(clock.zone).toInstant()
        .takeIf { it < Instant.now(clock).plusSeconds(DaySeconds) }?.toEpochMilli()

    private companion object {
        const val DaySeconds = 86_400L
    }
}

/** What counts until the reader says otherwise: what they read or began, unless it looks like a child's. */
private fun Past.countsAtFirst() = !forChildren && (opened || finished || stars != null)

/** [counts] follows what is known of the book now, unless the reader had decided. */
private fun Past.updatedTo(new: Past): Past {
    val now = with(new)
    return if (counts == countsAtFirst()) now.copy(counts = now.countsAtFirst()) else now
}

/** Both know the same book: a second edition in the file, or the same history a year later. */
private fun Past.with(new: Past) = copy(
    isbn = isbn ?: new.isbn,
    series = series ?: new.series,
    startedAt = listOfNotNull(startedAt, new.startedAt).minOrNull(),
    finishedAt = listOfNotNull(finishedAt, new.finishedAt).maxOrNull(),
    finished = finished || new.finished,
    opened = opened || new.opened,
    stars = new.stars ?: stars,
    minutes = listOfNotNull(minutes, new.minutes).maxOrNull(),
    forChildren = forChildren || new.forChildren
)
