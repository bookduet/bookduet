package org.bookduet.source.bookorbit

import org.bookduet.server.Made
import org.bookduet.server.Make
import org.bookduet.sources.Ahead
import org.bookduet.sources.Ahead.Progress
import org.bookduet.sources.Ahead.State
import org.bookduet.sources.Web

/** Whole books, read by one of our server's own voices. */
internal class BookorbitAhead(
    private val web: Web,
    private val voice: String,
    /** Calls what it is given with whether to name the book. */
    private val naming: suspend (suspend (Boolean) -> Unit) -> Unit
) : Ahead {

    override suspend fun of(key: String): Progress? =
        web.get<Made>("bookduet/made").books.find { it.key == key }?.let { book ->
            Progress(
                State.valueOf(book.state.name),
                book.chapters.map { if (it.sentences == 0) 1.0 else it.made.toDouble() / it.sentences },
                book.atNight
            )
        }

    override suspend fun make(key: String, book: Ahead.Book, atNight: Boolean) {
        val chapters = book.chapters.map { Make.Chapter(it.sentences, it.title) }
        naming { nameIt ->
            val name = book.name.takeIf { nameIt }
            web.send("PUT", "bookduet/made/$key", Make(book.title, book.author, voice, atNight, chapters, name))
        }
    }

    override suspend fun stop(key: String) {
        web.good(web.ask("POST", "bookduet/made/$key/stop"))
    }
}
