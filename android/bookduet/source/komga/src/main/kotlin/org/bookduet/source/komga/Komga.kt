package org.bookduet.source.komga

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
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

/** One server. It doesn't tell when what is known of a book was corrected, so each check reads everything. */
class Komga internal constructor(private val web: Web, connected: Connected, connections: Connections) : Source {
    override val login get() = web.login
    override val libraries = HiddenLibraries(connected, connections) {
        web.get<List<Shelf>>("api/v1/libraries")
            .map { Library(it.id, it.name, list<Book>("books", it.id, 0, 1).totalElements, true) }
    }
    override val sync = KomgaSync(web)

    override fun books(): Flow<List<FoundBook>> = flow {
        libraries.shown().forEach { library ->
            val series = everything<Series>("series", library.id).toList().flatten().associateBy { it.id }
            emitAll(
                everything<Book>("books", library.id).map { books ->
                    books.map {
                        it.asFound(series[it.seriesId], web.address("api/v1/books/${it.id}/thumbnail").toString())
                    }
                }
            )
        }
    }

    override suspend fun open(copy: Copy): Opened = Opened.There(web.address("api/v1/books/${copy.key}/file"))

    private inline fun <reified T> everything(what: String, library: String) = pages { page ->
        list<T>(what, library, page, AtOnce).let { Some(it.content, it.totalElements) }
    }

    private suspend inline fun <reified T> list(what: String, library: String, page: Int, size: Int): Listed<T> =
        web.get(
            "api/v1/$what",
            "library_id" to library,
            "deleted" to false,
            "page" to page,
            "size" to size,
            "sort" to "created,asc"
        )

    private companion object {
        const val AtOnce = 500
    }
}
