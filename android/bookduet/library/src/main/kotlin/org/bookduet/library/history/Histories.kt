package org.bookduet.library.history

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bookduet.library.offsetAt
import org.bookduet.store.Copying
import org.bookduet.store.Import
import org.bookduet.store.Imports
import org.bookduet.store.Past
import org.bookduet.store.PastBooks
import org.bookduet.store.PastNote
import org.bookduet.store.PastSitting
import org.bookduet.store.PlaceKind
import org.bookduet.store.genresText
import org.bookduet.store.plainTitle

/** What a chosen file turned out to be. */
sealed interface Came {
    /** Histories to look through: more than one when Amazon put Kindle and Audible in the same file. */
    data class Books(val imports: List<Long>) : Came

    /** A table of which the reader has to say what is in it. */
    data class Table(val import: Long) : Came
}

/** Brings reading histories into the phone's database, and takes them out again. */
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // What one can do with a history, and what a book of it becomes.
class Histories(
    val formats: Set<HistoryFormat>,
    private val imports: Imports,
    private val books: PastBooks,
    works: Copying,
    private val context: Context,
    private val clock: Clock
) {
    private val one = Mutex()
    private val own = OwnBooks(books)
    private val gifts = Gifts(books, works, clock)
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

    /**
     * Adds [found], or brings the same history up to date when it was brought before. The reader's choices stay. A file
     * that knows about as much as before is taken at its word: what it no longer says was wrong.
     */
    suspend fun bring(format: String, from: String, found: List<FoundPast>): Long = alone(Dispatchers.Default) {
        val named = found.filter { it.title.isNotBlank() }
        if (named.isEmpty()) throw HistoryProblem.Empty()
        if (named.size > Limits.Books) throw HistoryProblem.TooLarge()
        val file = NewerFile(named.map { it to it.toPast() })
        val before = imports.all().first().find { it.format == format && file.isSameHistory(books.all(it.id)) }
        val import = before?.id ?: imports.start(Import(format = format, from = from, at = clock.millis()))
        if (before != null) imports.update(before.copy(at = clock.millis(), from = from))
        // An older version may have had two names for one book.
        val old = books.all(import).groupBy(file::nameOf)
        val known = old.mapValues { (_, rows) -> rows.first() }
        // What a server knows is missing whenever it is out of reach.
        val isWhole = format != SourceHistory.Format && file.isWhole(known, books.sittings(import).map { it.same })
        renewSittings(import, file, old, isWhole)
        val lost = old.values.flatMap { it.drop(1) } + known.filterKeys { isWhole && it !in file.books }.values
        val _ = gifts.takeBack(lost)
        lost.forEach { books.delete(it.id) }
        gifts.tidy(lost)
        books.keep(
            file.books.values.map {
                known[it.same]?.let { old -> file.updated(old, isWhole) }
                    ?: it.copy(import = import, counts = it.countsAtFirst())
            }
        )
        own.match(import)
        leaveOutChildrens(import, known.keys)
        keepNotes(import, named)
        if (before?.done == true) gifts.renew(import)
        import
    }

    /** What was read when. A file that isn't the whole history only adds to it. */
    private suspend fun renewSittings(import: Long, file: NewerFile, old: Map<String, List<Past>>, isWhole: Boolean) {
        books.takeSittings(import)
        val named = books.namesInUse(import).toSet()
        old.forEach { (same, rows) ->
            // The others keep their name.
            rows.map { it.same }.filter { it != same && it in named && same in file.books }
                .forEach { books.rename(import, it, same) }
        }
        val sittings = file.sittings.flatMap { (same, sittings) -> sittings.mapNotNull { it.toPast(import, same) } }
        if (isWhole) {
            books.replaceSittings(import, sittings)
        } else {
            val there = books.sittings(import).groupBy { it.same to it.kind }
            val more = sittings.filterNot { new -> there[new.same to new.kind].orEmpty().any { it.overlaps(new) } }
            books.addSittings(more)
        }
    }

    private fun PastSitting.overlaps(other: PastSitting) = startedAt < other.endedAt && endedAt > other.startedAt

    /** Null for what can't have been. */
    private fun FoundSitting.toPast(import: Long, same: String): PastSitting? {
        val kind = if (heard) PlaceKind.Audio else PlaceKind.Text
        val long = endedAt - startedAt
        val isPossible = startedAt in 1..clock.millis() && long <= DaySeconds * SecondMillis && millis in 1..long
        return PastSitting(import, same, kind, startedAt, endedAt, millis, clock.offsetAt(startedAt))
            .takeIf { isPossible }
    }

    /** What the reader left in counts from now on, and is in the statistics. */
    suspend fun use(import: Long) = alone(Dispatchers.IO) {
        // It may be undone meanwhile.
        val brought = books.brought(import).first() ?: return@alone
        imports.update(brought.copy(done = true))
        gifts.renew(import)
        books.moveNotes(import)
    }

    /** After something else changed what counts. */
    suspend fun countAgain() = alone(Dispatchers.IO) { inUse().forEach { gifts.renew(it.id) } }

    private suspend fun inUse() =
        imports.all().first().filter { it.done && it.format !in setOf(Import.Liked, Import.Said) }

    /** One after the other: two at once would each forget what the other has just given. */
    private suspend fun <T> alone(on: CoroutineDispatcher, what: suspend () -> T): T =
        one.withLock { withContext(on) { what() } }

    suspend fun remove(import: Long) = alone(Dispatchers.IO) {
        val gave = books.gave(import)
        val free = gifts.takeBack(import)
        books.deleteMarks(import)
        waiting.forget(import)
        imports.delete(import)
        // Another history may know the same books, and gave nothing because this one had.
        inUse().forEach { gifts.renew(it.id, free) }
        gifts.tidy(gave)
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
                book.notes.map { it.toPastNote(import, book, same) }
            }
        )
        books.moveNotes(import)
    }

    private fun FoundPast.toPast() = Past(
        import = 0,
        title = plainTitle(title.trim().take(Limits.Letters), series),
        author = author.trim().take(Limits.Letters),
        isbn = isbn,
        series = series?.take(Limits.Letters),
        genres = genresText(genres),
        startedAt = startedOn?.toMillis(),
        finishedAt = finishedOn?.toMillis(),
        finished = finished || finishedOn != null,
        opened = opened || finished || startedOn != null,
        stars = stars,
        minutes = minutes,
        forChildren = looksForChildren(author, kinds + genres)
    )

    /** Its id comes from the name the file has for [book], which stays the same when [same] gets better. */
    private fun FoundNote.toPastNote(import: Long, book: FoundPast, same: String) = PastNote(
        import = import,
        id = "${UUID.nameUUIDFromBytes("${sameOf(book.title, book.author)} $text $note".toByteArray())}",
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
        const val SecondMillis = 1_000L
    }
}

/** What counts until the reader says otherwise: what they read or began, unless it looks like a child's. */
internal fun Past.countsAtFirst() = !forChildren && (opened || finished || stars != null)
