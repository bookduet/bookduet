package org.bookduet.source.bookorbit

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Headers
import okhttp3.HttpUrl
import org.bookduet.server.HasAdvice
import org.bookduet.sources.Changes
import org.bookduet.sources.Facts
import org.bookduet.sources.HiddenLibraries
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.Opened
import org.bookduet.sources.Some
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web
import org.bookduet.sources.at
import org.bookduet.sources.pages
import org.bookduet.store.AudioFormats
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook

/** Our own server, or the one it is a fork of. */
class Bookorbit internal constructor(
    private val web: Web,
    connected: Connected,
    connections: Connections,
    override val narration: BookorbitNarration
) : Source,
    Changes,
    HasAdvice {
    override val login get() = web.login
    override val changes get() = this
    override val libraries = HiddenLibraries(connected, connections) {
        web.get<List<Shelf>>("libraries").map { Library("${it.id}", it.name, it.bookCount, true) }
    }
    override val sync = BookorbitSync(web)
    private val atOnce = Semaphore(AtOnce)

    /** With the shared HTTP client the login comes by itself. */
    override suspend fun advice(): Pair<HttpUrl, Headers> = web.base.at("bookduet") to Headers.EMPTY

    override fun books(): Flow<List<FoundBook>> = flow {
        val few = libraries.shown().sumOf { it.books } <= Few
        emitAll(cards().map { some -> some.asFound { few || it.isAudio } })
    }

    override suspend fun open(copy: Copy): Opened {
        if (copy.format !in AudioFormats) {
            val file = web.get<Detail>("books/${copy.key}").files.find { it.format == copy.format }
                ?: throw SourceProblem.NotFound()
            return Opened.There(web.address("books/files/${file.id}/download"))
        }
        val manifest = web.get<Manifest>("audiobooks/${copy.key}/manifest")
        return Opened.Parts(
            manifest.assets.map { asset ->
                val address = web.address("audiobooks/${copy.key}/assets/${asset.assetId}/content")
                val title = manifest.chapters.find { it.assetId == asset.assetId && it.assetOffsetMs == 0L }?.title
                Opened.Part(Opened.There(address), title, asset.durationMs)
            }
        )
    }

    /** When something last changed, and how many books each library has. */
    override suspend fun state(): String {
        val newest = libraries.shown().map { page(it.id, 0, 1) to it.id }
        val last = newest.flatMap { (cards) -> cards.items }.maxOfOrNull { Facts.millis(it.updatedAt) ?: 0 }
        return (listOf("${last ?: 0}") + newest.map { (cards, id) -> "$id ${cards.total}" }).joinToString("\n")
    }

    /**
     * What changed comes first, and shows before the list is read to its end, for what is gone: of a very large library
     * that takes minutes. What is known of a book is asked and written only if it changed.
     */
    override suspend fun since(before: String): Changes.Changed? {
        val last = before.lines().first().toLongOrNull() ?: return null
        val shown = libraries.shown()
        val keys = mutableSetOf<String>()
        val changed = flow {
            shown.forEach { library ->
                emitAll(
                    cards(library).map { cards -> cards.filter { (Facts.millis(it.updatedAt) ?: 0) >= last } }
                        .takeWhile { it.isNotEmpty() }.map { it.asFound { _ -> true } }
                )
            }
            shown.forEach { library -> cards(library).collect { cards -> keys += cards.map { "${it.id}" } } }
        }
        return Changes.Changed(changed, keys)
    }

    private fun cards(): Flow<List<Card>> = flow { libraries.shown().forEach { emitAll(cards(it)) } }

    /** Those that changed last come first. */
    private fun cards(library: Library): Flow<List<Card>> =
        pages { number -> page(library.id, number, PageSize).let { Some(it.items, it.total) } }

    private suspend fun page(library: String, number: Int, size: Int): Cards = web.post(
        "libraries/$library/books",
        Query(listOf(Query.Sort("updatedAt", "desc")), Query.Pagination(number, size))
    )

    private suspend fun List<Card>.asFound(whole: (Card) -> Boolean): List<FoundBook> = coroutineScope {
        map { card ->
            async {
                val detail = if (whole(card)) atOnce.withPermit { web.get<Detail>("books/${card.id}") } else null
                card.asFound("${web.address("books/${card.id}/cover", "t" to card.coverVersion)}", detail)
            }
        }.awaitAll()
    }

    private companion object {
        const val PageSize = 200

        /** Up to here every book's description is asked for too, one by one. */
        const val Few = 5000
        const val AtOnce = 6
    }
}
