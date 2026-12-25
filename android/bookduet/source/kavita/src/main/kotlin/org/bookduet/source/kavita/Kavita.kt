package org.bookduet.source.kavita

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.bookduet.sources.HiddenLibraries
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.Opened
import org.bookduet.sources.Some
import org.bookduet.sources.Source
import org.bookduet.sources.Web
import org.bookduet.sources.pages
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook

/** One server. It lists series, and has to be asked for the books in each. */
class Kavita internal constructor(private val web: Web, connected: Connected, connections: Connections) : Source {
    override val login get() = web.login
    override val libraries = HiddenLibraries(connected, connections) {
        web.get<List<Shelf>>("api/Library/libraries")
            .map { Library("${it.id}", it.name, series(it.id, 0, 1).inAll, true) }
    }
    override val sync = KavitaSync(web)

    override fun books(): Flow<List<FoundBook>> = flow {
        libraries.shown().forEach { library ->
            emitAll(pages { page -> series(library.id.toInt(), page, AtOnce) }.map { found(it) })
        }
    }

    private suspend fun found(series: List<Series>): List<FoundBook> = coroutineScope {
        val turns = Semaphore(Together)
        series.map { one ->
            async {
                turns.withPermit { web.get<SeriesDetail>("api/Series/series-detail", "seriesId" to one.id) }
                    .asFound(one) { web.address("api/Image/chapter-cover", "chapterId" to it.id).toString() }
            }
        }.awaitAll().flatten()
    }

    override suspend fun open(copy: Copy): Opened =
        Opened.There(web.address("api/Download/chapter", "chapterId" to copy.key))

    private suspend fun series(library: Int, page: Int, size: Int): Some<Series> {
        val asked = Web.Json.encodeToString(SeriesAsked.of(library))
        val answer = web.ask("POST", "api/Series/all-v2", asked, "PageNumber" to page + 1, "PageSize" to size)
        val series = web.read<List<Series>>(answer)
        val told = answer.headers["Pagination"]?.let { Web.Json.decodeFromString<Pagination>(it) }
        return Some(series, told?.totalItems ?: series.size)
    }

    private companion object {
        const val AtOnce = 100

        /** How many series are asked for at the same time. */
        const val Together = 4
    }
}
