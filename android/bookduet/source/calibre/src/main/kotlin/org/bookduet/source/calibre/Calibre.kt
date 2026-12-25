package org.bookduet.source.calibre

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.bookduet.sources.Changes
import org.bookduet.sources.HiddenLibraries
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.Opened
import org.bookduet.sources.Source
import org.bookduet.sources.Sync
import org.bookduet.sources.Web
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.store.Copy
import org.bookduet.store.FoundBook

/** One server with one or more libraries. A book's key is its library and its number there. */
class Calibre internal constructor(private val web: Web, connected: Connected, connections: Connections) :
    Source,
    Changes {
    override val login get() = web.login
    override val changes get() = this
    override val libraries = HiddenLibraries(connected, connections) {
        web.get<LibraryInfo>(LibraryInfo.Path).libraries.map { (id, name) -> Library(id, name, ids(id, 0).total, true) }
    }

    /** Calibre keeps places for a user, not for whoever comes along. */
    override val sync: Sync? = if (web.login == null) null else CalibreSync(web)

    override fun books(): Flow<List<FoundBook>> = flow {
        libraries.shown().forEach { library ->
            ids(library.id).ids.chunked(AtOnce).forEach { emit(found(library.id, it).map { (_, book) -> book }) }
        }
    }

    override suspend fun open(copy: Copy): Opened {
        val (library, id) = keyOf(copy.key)
        return Opened.There(web.address("get/${copy.format.uppercase()}/$id/$library"))
    }

    /** For each library its size and when a book in it last changed. */
    override suspend fun state(): String = libraries.shown().map { library ->
        val newest = ids(library.id, 1)
        val changed = found(library.id, newest.ids).firstOrNull()?.first.orEmpty()
        "$changed ${newest.total} ${library.id}"
    }.joinToString("\n")

    override suspend fun since(before: String): Changes.Changed? {
        // Every library was hidden.
        if (before.isEmpty()) return null
        val times = before.lines().associate { it.split(' ', limit = 3).let { (time, _, library) -> library to time } }
        val shown = libraries.shown().map { it.id }
        if (times.keys != shown.toSet()) return null
        val all = shown.associateWith { ids(it).ids }
        val books = flow {
            all.forEach { (library, ids) ->
                // The last changed come first.
                for (some in ids.chunked(AtOnce)) {
                    val new = found(library, some).takeWhile { (changed, _) -> changed >= times.getValue(library) }
                    emit(new.map { (_, book) -> book })
                    if (new.size < some.size) break
                }
            }
        }
        return Changes.Changed(books, all.flatMap { (library, ids) -> ids.map { "$library:$it" } })
    }

    private suspend fun ids(library: String, atMost: Int = Int.MAX_VALUE): SearchAnswer =
        web.get("ajax/search/$library", "num" to atMost, "sort" to "last_modified", "sort_order" to "desc")

    /** The books with [ids], each with the time it last changed. */
    private suspend fun found(library: String, ids: List<Int>): List<Pair<String, FoundBook>> {
        if (ids.isEmpty()) return emptyList()
        val path = "ajax/books/$library"
        val books = web.get<Map<String, Metadata?>>(path, "ids" to ids.joinToString(","), "category_urls" to false)
        return ids.mapNotNull { id ->
            // One that was deleted a moment ago is null.
            val book = books["$id"] ?: return@mapNotNull null
            book.changed to book.asFound("$library:$id", web.address("get/cover/$id/$library").toString())
        }
    }

    private companion object {
        const val AtOnce = 200
    }
}

/** The library and the number that a key is made of. */
internal fun keyOf(key: String) = key.substringBeforeLast(':') to key.substringAfterLast(':')
