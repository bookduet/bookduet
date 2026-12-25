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
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.sources.Sync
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
    private val free = sources.kinds.filter { it.shown.group == SourceKind.Group.Free }.map { it.id }

    /** The names of the reader's own sources, for the row that offers this. A free library knows nothing of them. */
    val names: Flow<List<String>> = sources.connected.map { all -> all.filter { it.kind !in free }.map { it.name } }

    /** Reads them all into one import. Throws [HistoryProblem.Empty] when none knows of anything read. */
    suspend fun bring(): Long {
        val read = sources.connected.first().flatMap { read(it.id) }
        return histories.bring(Format, names.first().joinToString(", "), read)
    }

    private suspend fun read(id: String): List<FoundPast> {
        val source = sources.source(id)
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
                    async { few.withPermit { book.with(sync) } }
                }.awaitAll()
            }
        } catch (_: SourceProblem) {
            found
        }
    }

    private suspend fun SourceBook.with(sync: Sync): SourceBook {
        if (finishedAt == null) {
            sync.finished(key)?.at?.let { return copy(finishedAt = it, fraction = 1.0, touched = true) }
        }
        val place = sync.places(key).maxByOrNull { it.fraction }?.takeIf { it.fraction > fraction } ?: return this
        return copy(fraction = place.fraction, seenAt = place.seenAt, touched = true)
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
