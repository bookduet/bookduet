package org.bookduet.library.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.library.Settings
import org.bookduet.library.SourceChoices
import org.bookduet.sources.SourceProblem

/** Finds the servers that keep what the reader does in a book, as far as the reader lets them. */
internal class Servers(private val parts: SyncParts, private val settings: Settings) {
    /** Our own, which knows the book by its name. Null when there is none, or when it isn't to know. */
    suspend fun ours(work: Long): Server? {
        val book = parts.books.work(work).first() ?: return null
        // It may have to look the book up first. The other servers needn't wait for that.
        val asked = withTimeoutOrNull(Patience) { listOfNotNull(parts.byName.find(book)) }
            ?: throw SourceProblem.Unreachable("", null)
        val found = asked.singleOrNull() ?: return null
        val on = settings.of(SourceChoices(found.source).places).first()
        return Server(
            "${found.source}/ours ${found.key}",
            found.source,
            aheadOf(found.source),
            found.key,
            found.sync,
            emptyList(),
            parts.books.copies(work),
            keepsPlaces = true,
            keepsTime = false
        ).takeIf { on }
    }

    private suspend fun aheadOf(source: String): () -> Long {
        val host = parts.sources.connected.first().find { it.id == source }?.address?.toHttpUrlOrNull()?.host
        return { parts.clocks.ahead(host) }
    }

    /** Those the book is from. */
    suspend fun sources(work: Long): List<Server> {
        val all = parts.books.copies(work)
        return all.groupBy { it.source to it.key }.mapNotNull { (from, files) ->
            val (source, key) = from
            val sync = parts.sources.source(source)?.sync ?: return@mapNotNull null
            val choices = SourceChoices(source)
            val places = settings.of(choices.places).first()
            val time = sync.time && settings.of(choices.stats).first()
            val ahead = aheadOf(source)
            Server("$source $key", source, ahead, key, sync, files, all, places, time).takeIf { places || time }
        }
    }

    private companion object {
        const val Patience = 5_000L
    }
}
