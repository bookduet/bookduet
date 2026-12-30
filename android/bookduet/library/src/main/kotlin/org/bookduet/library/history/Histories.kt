package org.bookduet.library.history

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.time.Clock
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
import org.bookduet.store.Match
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

/** A history as [Histories.take] has kept it. */
class Taken(val import: Long, val all: List<KnownPast>)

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
        forget(old.values.flatMap { it.drop(1) } + known.filterKeys { isWhole && it !in file.books }.values)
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

    private suspend fun forget(lost: List<Past>) {
        val _ = gifts.takeBack(lost)
        lost.forEach { books.delete(it.id) }
        gifts.tidy(lost)
    }

    /** All that is in a history, in the order of the names. */
    suspend fun known(import: Long): List<KnownPast> = withContext(Dispatchers.Default) {
        val sittings = books.sittings(import).groupBy { it.same }
        books.all(import).sortedBy { it.same }.map { past ->
            val read = sittings[past.same].orEmpty().map {
                FoundSitting(it.startedAt, it.endedAt, it.millis, heard = it.kind == PlaceKind.Audio)
            }
            past.run {
                KnownPast(
                    FoundPast(
                        title, author, isbn, series, startedAt?.let(clock::dayAtNoon),
                        finishedAt?.let(clock::dayAtNoon), finished, opened, stars, minutes,
                        genres = genres.orEmpty().lines().filter { it.isNotEmpty() }, sittings = read
                    ),
                    counts,
                    forChildren,
                    key.takeIf { match == Match.Found }
                )
            }
        }
    }

    /**
     * Has a history as our server knows it, where the reader said what counts. It takes the place of [import], or is a
     * new one that the reader there called [name]. Which of the reader's own a book is stays as it is known here.
     * Null when the history isn't [from] any more: the reader changed it or took it out meanwhile, and nothing is done.
     */
    suspend fun take(
        import: Long?,
        format: String,
        name: String,
        all: List<KnownPast>,
        from: List<KnownPast> = emptyList()
    ): Taken? =
        alone(Dispatchers.Default) {
            val now = imports.all().first()
            val isSame = if (import != null) now.any { it.id == import } && known(import) == from
            else format != Import.Said || now.none { it.format == Import.Said }
            if (!isSame) return@alone null
            val id = import
                ?: imports.start(Import(format = format, from = named(format, name), at = clock.millis(), done = true))
            val before = books.all(id)
            fun nameOf(past: Past) = sameOf(past.title, past.author)
            val old = before.associateBy(::nameOf)
            val there = all.filter { it.book.title.isNotBlank() }.associateBy { it.book.toPast().same }
            // What isn't for the reader goes with their stars, not with the other books they told of.
            val isLeft = { past: Past -> format == Import.Said && past.isOnlyRefused }
            forget(before.filter { it !== old[nameOf(it)] || nameOf(it) !in there && !isLeft(it) })
            books.keep(there.map { (same, known) -> known.toPast(id, old[same]) })
            // Only the phone knows what time it was where the reader was.
            val timed = books.sittings(id).associateBy { Triple(it.same, it.kind, it.startedAt) }
            val sittings = there.flatMap { (same, known) ->
                known.book.sittings.mapNotNull { it.toPast(id, old[same]?.same ?: same) }
            }
            books.replaceSittings(
                id,
                sittings.map {
                    it.copy(utcOffset = timed[Triple(it.same, it.kind, it.startedAt)]?.utcOffset ?: it.utcOffset)
                }
            )
            own.match(id)
            gifts.renew(id)
            books.moveNotes(id)
            Taken(id, known(id))
        }

    private fun KnownPast.toPast(import: Long, old: Past?): Past {
        val new = book.toPast()
        val past = new.copy(import = import, counts = counts, forChildren = forChildren).let {
            if (key == null) it else it.copy(match = Match.Found, key = key)
        }
        if (old == null) return past
        val isSame = key == null || key == old.key
        return past.copy(
            id = old.id,
            same = old.same,
            // The reader may be in another part of the world by now.
            startedAt = old.startedAt.takeIf { it?.let(clock::dayAtNoon) == book.startedOn } ?: new.startedAt,
            finishedAt = old.finishedAt.takeIf { it?.let(clock::dayAtNoon) == book.finishedOn } ?: new.finishedAt,
            match = if (isSame) old.match else Match.Found,
            work = old.work.takeIf { isSame },
            key = if (isSame) old.key else key,
            gaveTo = old.gaveTo,
            gaveStart = old.gaveStart,
            gaveFinish = old.gaveFinish,
            gaveStars = old.gaveStars,
            tookFinish = old.tookFinish
        )
    }

    /** What the reader sees it called: a table by its name, all others by where they are from. */
    private fun named(format: String, name: String): String =
        formats.find { it.id == format && (it.table == null || name.isEmpty()) }?.let { context.getString(it.name) }
            ?: name

    /** What a server has to know of the name: nothing when it is only that of the format. */
    fun nameFor(import: Import): String = import.from.takeIf { it != named(import.format, "") }.orEmpty()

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

    /** After the reader said something else of a book that they don't have. */
    suspend fun saidAgain(import: Long) = alone(Dispatchers.IO) { gifts.renew(import) }

    private suspend fun inUse() = imports.all().first().filter { it.done && it.format != Import.Liked }

    /** One after the other: two at once would each forget what the other has just given. */
    private suspend fun <T> alone(on: CoroutineDispatcher, what: suspend () -> T): T =
        one.withLock { withContext(on) { what() } }

    suspend fun remove(import: Long) = alone(Dispatchers.IO) {
        books.deleteMarks(import)
        delete(import)
    }

    /** Both are the same history, and [into] has all books of [copied]. What only the phone knows of these stays. */
    suspend fun join(copied: Long, into: Long) = alone(Dispatchers.IO) {
        books.passNotes(copied, into)
        val known = books.all(copied).filter { it.match == Match.Found && it.work != null || it.match == Match.Refused }
            .associateBy { it.same }
        books.change(
            books.all(into).filter { it.isOpen }.mapNotNull { one ->
                known[one.same]?.let { one.copy(match = it.match, work = it.work, key = one.key ?: it.key) }
            }
        )
        delete(copied)
    }

    /** Which of the reader's own books it is isn't known for sure. Our server may know the book all the same. */
    private val Past.isOpen get() = match == Match.Unsure || match != Match.Refused && work == null

    private suspend fun delete(import: Long) {
        val gave = books.gave(import)
        val free = gifts.takeBack(import)
        waiting.forget(import)
        imports.delete(import)
        // Another history may know the same books, and gave nothing because this one had.
        inUse().forEach { gifts.renew(it.id, free) }
        imports.all().first().forEach { books.moveNotes(it.id) }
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
        startedAt = startedOn?.let(clock::noonOf),
        finishedAt = finishedOn?.let(clock::noonOf),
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
        madeAt = on?.let(clock::noonOf) ?: clock.millis()
    )

    private companion object {
        const val DaySeconds = 86_400L
        const val SecondMillis = 1_000L
    }
}

/** Said of a book that was never read: it isn't for the reader, and that is all. */
internal val Past.isOnlyRefused get() = !counts && !finished && stars == null

/** What counts until the reader says otherwise: what they read or began, unless it looks like a child's. */
internal fun Past.countsAtFirst() = !forChildren && (opened || finished || stars != null)
