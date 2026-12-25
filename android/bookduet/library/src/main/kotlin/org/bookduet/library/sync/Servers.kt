package org.bookduet.library.sync

import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.library.Settings
import org.bookduet.library.SourceChoices
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Exchanged

/** Finds the servers that keep what the reader does in a book, as far as the reader lets them. */
internal class Servers(private val parts: SyncParts, private val settings: Settings) {
    /** Whose books each source shows, and where: another account has notes and places of its own. */
    private suspend fun accounts() =
        parts.sources.connected.first().associate { it.id to "${it.user.orEmpty()} ${it.address.orEmpty()}" }

    /**
     * Runs [find] with [accounts]. What a source said to one account would be wrong for another, so when the reader
     * changes one just now, all are asked later.
     */
    private suspend fun <T> steady(find: suspend (Map<String, String>) -> T): T {
        val before = accounts()
        return find(before).also { if (accounts() != before) throw SourceProblem.Broken("changed just now") }
    }

    /** Our own, which knows the book by its name. Null when there is none, or when it isn't to know. */
    suspend fun ours(work: Long): Server? = steady { ours(work, it) }

    private suspend fun ours(work: Long, accounts: Map<String, String>): Server? {
        val book = parts.books.work(work).first() ?: return null
        val found = parts.byName.find(book) ?: return null
        val on = settings.of(SourceChoices(found.source).places).first()
        return Server(
            "${found.source}${Exchanged.Ours} ${accounts[found.source]} ${found.key}",
            found.source,
            // It asks what time it is here, and tells times by that.
            { 0 },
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

    /** The sources that keep anything of what the reader does. */
    suspend fun keepers(): List<String> =
        parts.sources.connected.first().map { it.id }.filter { parts.sources.source(it)?.sync != null }

    /** Those the book is from. */
    suspend fun sources(work: Long): List<Server> = steady { sources(work, it) }

    private suspend fun sources(work: Long, accounts: Map<String, String>): List<Server> {
        val all = parts.books.copies(work)
        return all.groupBy { it.source to it.key }.mapNotNull { (from, files) ->
            val (source, key) = from
            val sync = parts.sources.source(source)?.sync ?: return@mapNotNull null
            val choices = SourceChoices(source)
            val places = settings.of(choices.places).first()
            val time = sync.time && settings.of(choices.stats).first()
            val ahead = aheadOf(source)
            val id = "$source ${accounts[source]} $key"
            Server(id, source, ahead, key, sync, files, all, places, time).takeIf { places || time }
        }
    }
}
