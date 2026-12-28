package org.bookduet.screen.home

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.bookduet.library.Aloud
import org.bookduet.library.Goals
import org.bookduet.library.Hearing
import org.bookduet.library.NextReads
import org.bookduet.library.OwnRows
import org.bookduet.library.ReadingTime
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.nav.LibraryPart
import org.bookduet.nav.To
import org.bookduet.server.KnownBook
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Marks
import org.bookduet.store.Other
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.toSuggestion

/** The parts of Home that are about what the reader has and does. Only the phone is asked. */
@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class OwnPieces(
    private val shelf: Shelf,
    private val rows: OwnRows,
    private val next: NextReads,
    private val aloud: Aloud,
    private val time: ReadingTime,
    private val settings: Settings,
    private val marks: Marks
) {
    /** The book to go on with, among all or only the [saved]. Whether it can be heard is said when that is known. */
    fun goOn(saved: Boolean): Flow<List<Piece>> {
        val book = shelf.lastOpened(saved)
        val heard = book.map { it?.work?.id }.distinctUntilChanged().flatMapLatest { work ->
            val hearing = work?.let(aloud::of) ?: emptyFlow()
            hearing.map<_, Hearing?> { it }.onStart { emit(null) }.map { work to it }
        }
        return combine(book, heard, rows.openNow(MostOpen + 1)) { last, (work, hearing), open ->
            val others = open.filter { it.work.id != last?.work?.id && (!saved || it.saved) }.take(MostOpen)
            listOfNotNull(last?.let { Piece.GoOn(it, hearing.takeIf { _ -> last.work.id == work }, others) })
        }
    }

    /** Nothing while there is nothing to tell. */
    fun week(): Flow<List<Piece>> = combine(
        time.today,
        time.lastDays(Days),
        time.finishedThisYear,
        settings.of(Goals.Yearly)
    ) { today, days, finished, goal ->
        val read = days.associate { it.day to it.millis }
        val each = List(Days) { read[today.toEpochDay() - Days + 1 + it] ?: 0 }
        val week = Piece.Week(each.sum(), each.map { it > 0 }, finished, goal, today.year)
        listOf(week).filter { it.millis > 0 || it.finished > 0 }
    }

    fun series(): Flow<List<Piece>> = next.nextParts(MostParts).map { parts ->
        listOf(Piece.Series(parts)).filter { parts.isNotEmpty() }
    }

    fun added(): Flow<List<Piece>> = rows.justAdded(InRow).map { row(HomePart.Added, it) }

    fun saved(): Flow<List<Piece>> = rows.saved(MostSaved).map { row(HomePart.Saved, it) }

    fun authors(): Flow<List<Piece>> =
        rows.byAuthorsRead(InRow).map { row(HomePart.Authors, it, To.Library(LibraryPart.Authors)) }

    fun wanted(): Flow<List<Piece>> = rows.wanted.map { (list, yours, others) ->
        val books = (yours.map { it.toSuggestion() } + others.map { Suggestion(it.toKnown()) }).distinctBy { it.key }
        listOf(Piece.Row(HomePart.Wanted, books.take(InRow), all = To.Library(list = list)))
            .filter { books.isNotEmpty() }
    }

    /** Another one each day. */
    fun passage(): Flow<List<Piece>> = combine(marks.all(), time.today) { all, today ->
        val marked = all.filter { it.kind == MarkKind.Highlight && !it.text.isNullOrBlank() }.sortedBy(Mark::id)
        marked.getOrNull(if (marked.isEmpty()) 0 else Math.floorMod(today.toEpochDay(), marked.size))
    }.distinctUntilChanged().flatMapLatest { mark ->
        if (mark == null) flowOf(emptyList()) else shelf.book(mark.work).map { book ->
            listOfNotNull(book?.let { Piece.Passage(mark, it.work.title) })
        }
    }

    private fun row(part: HomePart, books: List<ShelfBook>, all: To? = null) =
        listOf(Piece.Row(part, books.map { it.toSuggestion() }, all = all)).filter { books.isNotEmpty() }

    private fun Other.toKnown() =
        KnownBook(key, title, author, series, seriesNumber, language, cover = cover)

    private companion object {
        const val Days = 7
        const val MostParts = 3
        const val MostOpen = 5
        const val InRow = 20

        /** Without a connection these are all there is. */
        const val MostSaved = 200
    }
}
