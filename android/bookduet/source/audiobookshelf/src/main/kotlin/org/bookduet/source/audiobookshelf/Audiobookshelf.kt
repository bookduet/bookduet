package org.bookduet.source.audiobookshelf

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.bookduet.sources.Changes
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

/** One server. A podcast is a book whose parts are its episodes. */
class Audiobookshelf internal constructor(private val web: Web, connected: Connected, connections: Connections) :
    Source,
    Changes {
    override val login get() = web.login
    override val changes get() = this
    override val libraries = HiddenLibraries(connected, connections) {
        web.get<Shelves>("api/libraries").libraries.map { Library(it.id, it.name, page(it.id, 0, 1).total, true) }
    }
    override val sync = AudiobookshelfSync(web)

    override fun books(): Flow<List<FoundBook>> = flow {
        libraries.shown().forEach { library ->
            emitAll(
                pages { number -> page(library.id, number, AtOnce).let { Some(it.results, it.total) } }.map { items ->
                    items.map { it.asFound(web.address("api/items/${it.id}/cover").toString()) }
                }
            )
        }
    }

    override suspend fun open(copy: Copy): Opened {
        if (copy.format != Item.Audio) return Opened.There(web.address("api/items/${copy.key}/ebook"))
        val files = web.get<Opening>("api/items/${copy.key}", "expanded" to 1).media
        val episodes = files.episodes.sortedBy { it.publishedAt ?: 0 }.map { it.audioFile to it.title }
        val parts = episodes.ifEmpty {
            files.tracks.map { track -> track to files.chapters.find { it.start == track.startOffset }?.title }
        }
        return Opened.Parts(
            parts.map { (file, title) ->
                val address = web.address("api/items/${copy.key}/file/${file.ino}")
                Opened.Part(Opened.There(address), title, (file.duration * Second).toLong())
            }
        )
    }

    /** For each library its size and when something in it last changed. */
    override suspend fun state(): String = libraries.shown().map { library ->
        val newest = page(library.id, 0, 1, "sort" to "updatedAt", "desc" to 1)
        "${newest.results.firstOrNull()?.updatedAt} ${newest.total} ${library.id}"
    }.joinToString("\n")

    private suspend fun page(library: String, number: Int, size: Int, vararg order: Pair<String, Any>): Items =
        web.get("api/libraries/$library/items", "limit" to size, "page" to number, *order)

    private companion object {
        const val AtOnce = 200
        const val Second = 1000
    }
}
