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
    private val scope: CoroutineScope,
    /** For what must be written down even when the reader leaves at once. */
    private val keeping: CoroutineScope,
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

    /** A highlight over the selected words. Where in the book they are is known a little later than what they are. */
    fun highlight(selected: FromPage.Selected, colour: Int, note: String? = null) {
        val here = book.state.value.spot?.start ?: 0.0
        val new = new(MarkKind.Highlight, selected.cfi, here).copy(text = selected.text, note = note, colour = colour)
        val kept = keeping.launch { marks.put(new) }
        scope.launch {
            val at = book.where(listOf(selected.cfi))[selected.cfi] ?: return@launch
            kept.join()
            val made = all.first { it.any { mark -> mark.id == new.id } }.first { it.id == new.id }
            marks.put(placed(made, at).copy(changedAt = clock.millis(), sent = false))
        }
    }

    /** Marks the page that is shown, or takes its bookmark away. */
    suspend fun toggleBookmark(): Undo {
        val spot = book.state.value.spot ?: return Undo {}
        // Not from `all`, which may be a moment behind.
        val there = marks.of(work).first().filter { it.id in spot.bookmarks }
        if (there.isNotEmpty()) {
            val back = there.map { delete(it) }
            return Undo { back.forEach { it.undo() } }
        }
        val new = new(MarkKind.Bookmark, spot.cfi, spot.start).also { marks.put(it) }
        return Undo { delete(new) }
    }

    fun change(mark: Mark, note: String?, colour: Int) {
        val changed = mark.copy(note = note, colour = colour, changedAt = clock.millis(), sent = false)
        keeping.launch { marks.put(changed) }
    }

    suspend fun delete(mark: Mark): Undo {
        marks.put(mark.copy(deleted = true, changedAt = clock.millis(), sent = false))
        return Undo { marks.put(mark.copy(changedAt = clock.millis(), sent = false)) }
    }

    private fun new(kind: MarkKind, cfi: String, at: Double) = placed(
        Mark(
            UUID.randomUUID().toString(),
            work,
            kind,
            at = cfi,
            fraction = at,
            madeAt = clock.millis(),
            copy = book.state.value.copy?.id
        ),
        at
    )

    private fun placed(mark: Mark, at: Double): Mark {
        val now = book.state.value
        val chapter = now.chapters.at(at)?.title ?: now.chapter?.title
        return mark.copy(fraction = at, chapter = chapter, page = now.length?.page(at))
    }
}
