package org.bookduet.screen.stats

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.bookduet.store.MarkInBook
import org.bookduet.store.Stats
import org.bookduet.store.hasWords

/** Every highlight, note and bookmark, of all books. */
@Inject
class Notes(stats: Stats, private val clock: Clock) {
    val all: Flow<List<NoteOn>> = stats.marks().map { marks ->
        marks.map { NoteOn(it, Instant.ofEpochMilli(it.mark.madeAt).atZone(clock.zone).toLocalDate()) }
    }.flowOn(Dispatchers.Default)

    /** Those with every word of [search] in the text, the note, the chapter or the title of the book. */
    fun found(search: Flow<String>): Flow<FoundNotes> = combine(all, search.conflate()) { all, words ->
        FoundNotes(all.size, if (words.isBlank()) all else all.filter { hasWords(it.found.words(), words) })
    }.flowOn(Dispatchers.Default)

    private fun MarkInBook.words() = listOfNotNull(mark.text, mark.note, mark.chapter, title, author).joinToString(" ")
}
