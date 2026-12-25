package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.PastBooks
import org.bookduet.store.SourceBook

/**
 * What the connected sources know of the reader: how far they are in each book, as other apps told a server, and what
 * the phone itself remembers of a source's books.
 */
@Inject
class SourceHistory(
    private val sources: Sources,
    private val books: PastBooks,
    private val histories: Histories,
    private val clock: Clock
) {
    /** The names of the sources there are, for the row that offers this. */
    val names: Flow<List<String>> = sources.connected.map { all -> all.map { it.name } }

    /** Reads them all into one import. Throws [HistoryProblem.Empty] when none knows of anything read. */
    suspend fun bring(): Long {
        val read = sources.connected.first().flatMap { read(it.id, it.kind) }
        return histories.bring(Format, names.first().joinToString(", "), read)
    }

    private suspend fun read(id: String, kind: String): List<FoundPast> {
        // The source may be of a kind that this version doesn't have.
        val source = if (sources.kinds.any { it.id == kind }) sources.source(id) else null
        val found = books.ofSource(id, all = source?.sync != null, MostAsked)
        return (source?.let { asked(it, found) } ?: found).filter { it.touched }.map { it.toFound() }
    }

    /** A server is asked about a few books at a time. The first time it doesn't answer is the last time it is asked. */
    private suspend fun asked(source: Source, found: List<SourceBook>): List<SourceBook> {
        val sync = source.sync ?: return found
        val few = Semaphore(AtOnce)
        return try {
            coroutineScope {
                found.map { book ->
                    async {
                        val place = few.withPermit { sync.places(book.key) }.maxByOrNull { it.fraction }
                        if (place == null || place.fraction <= book.fraction) {
                            book
                        } else {
                            book.copy(fraction = place.fraction, seenAt = place.seenAt, touched = true)
                        }
                    }
                }.awaitAll()
            }
        } catch (_: SourceProblem) {
            found
        }
    }

    private fun SourceBook.toFound(): FoundPast {
        val finished = finishedAt != null || fraction >= AsGoodAsFinished
        return FoundPast(
            title = title,
            author = author,
            isbn = isbn,
            series = series,
            startedOn = startedAt?.toDay(),
            finishedOn = finishedAt?.toDay() ?: seenAt?.takeIf { finished }?.toDay(),
            finished = finished,
            opened = fraction > 0,
            stars = stars?.toDouble(),
            kinds = genres.orEmpty().lines()
        )
    }

    private fun Long.toDay(): LocalDate = Instant.ofEpochMilli(this).atZone(clock.zone).toLocalDate()

    companion object {
        /** In place of the id of a [HistoryFormat]: this one isn't a file. */
        const val Format = "sources"

        /** Nobody reads the credits. */
        private const val AsGoodAsFinished = 0.98
        private const val MostAsked = 2_000
        private const val AtOnce = 6
    }
}
