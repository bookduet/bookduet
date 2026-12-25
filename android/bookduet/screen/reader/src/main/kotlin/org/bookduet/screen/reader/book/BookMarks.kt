package org.bookduet.screen.reader.book

import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Undo
import org.bookduet.screen.reader.look.Markers
import org.bookduet.screen.reader.look.asWritten
import org.bookduet.screen.reader.page.DrawnBookmark
import org.bookduet.screen.reader.page.DrawnHighlight
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Marks

/** The highlights, notes and bookmarks of an open book. The database has them; the page draws what is there. */
class BookMarks internal constructor(
    private val work: Long,
    private val marks: Marks,
    private val clock: Clock,
    scope: CoroutineScope,
    private val book: OpenBook
) {
    val all: StateFlow<List<Mark>> = marks.of(work).stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch { all.collect { draw() } }
        scope.launch {
            combine(all, book.state.map { it.length != null }.distinctUntilChanged()) { all, measured ->
                if (measured) all else emptyList()
            }.collect { locate(it) }
        }
    }

    /** A server tells the exact place of a mark that was made elsewhere, but not how far into the book that is. */
    private suspend fun locate(marks: List<Mark>) {
        val now = book.state.value
        val lost = marks.filter { it.fraction == 0.0 && it.page == null && isCfi(it.at) && it.copy == now.copy?.id }
        if (lost.isEmpty()) return
        val places = book.where(lost.map { it.at })
        lost.forEach { mark ->
            val at = places[mark.at] ?: return@forEach
            val chapter = mark.chapter ?: now.chapters.at(at)?.title
            this.marks.put(mark.copy(fraction = at, page = now.length?.page(at), chapter = chapter))
        }
    }

    /** Marks made in another copy have no exact place in this one: they are in the list only. */
    internal fun draw() {
        val copy = book.state.value.copy?.id
        val here = all.value.filter { !it.inAudio && isCfi(it.at) && (it.copy == null || it.copy == copy) }
        val (highlights, bookmarks) = here.partition { it.kind == MarkKind.Highlight }
        book.tell(ToPage.Highlights(highlights.map(::drawn)))
        book.tell(ToPage.Bookmarks(bookmarks.map { DrawnBookmark(it.id, it.at) }))
    }

    private fun drawn(mark: Mark) =
        DrawnHighlight(mark.id, mark.at, Markers[mark.colour.coerceIn(Markers.indices)].asWritten(), mark.note != null)

    /** A highlight over the selected words. */
    suspend fun highlight(selected: FromPage.Selected, colour: Int, note: String? = null): Mark {
        val now = book.state.value
        val at = book.where(listOf(selected.cfi))[selected.cfi] ?: now.spot?.start ?: 0.0
        return new(MarkKind.Highlight, selected.cfi, at).copy(text = selected.text, note = note, colour = colour)
            .also { marks.put(it) }
    }

    /** Marks the page that is shown, or takes its bookmark away. */
    suspend fun toggleBookmark(): Undo {
        val spot = book.state.value.spot ?: return Undo {}
        val there = all.first().filter { it.id in spot.bookmarks }
        if (there.isNotEmpty()) {
            there.forEach { delete(it) }
            return Undo { there.forEach { marks.put(it) } }
        }
        val new = new(MarkKind.Bookmark, spot.cfi, spot.start).also { marks.put(it) }
        return Undo { delete(new) }
    }

    suspend fun change(mark: Mark, note: String?, colour: Int) =
        marks.put(mark.copy(note = note, colour = colour, changedAt = clock.millis(), sent = false))

    suspend fun delete(mark: Mark): Undo {
        marks.put(mark.copy(deleted = true, changedAt = clock.millis(), sent = false))
        return Undo { marks.put(mark.copy(changedAt = clock.millis(), sent = false)) }
    }

    private fun new(kind: MarkKind, cfi: String, at: Double): Mark {
        val now = book.state.value
        return Mark(
            UUID.randomUUID().toString(),
            work,
            kind,
            at = cfi,
            fraction = at,
            chapter = now.chapters.at(at)?.title ?: now.chapter?.title,
            page = now.length?.page(at),
            madeAt = clock.millis(),
            copy = now.copy?.id
        )
    }
}
