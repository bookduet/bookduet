package org.bookduet.source.bookorbit

import org.bookduet.server.Made
import org.bookduet.server.Make
import org.bookduet.source.bookorbit.BookorbitNarration.Takes
import org.bookduet.sources.Ahead
import org.bookduet.sources.Ahead.Progress
import org.bookduet.sources.Ahead.State
import org.bookduet.sources.Web

/** Whole books, read by one of our server's own voices. */
internal class BookorbitAhead(
    private val web: Web,
    private val voice: String,
    /** Calls what it is given with what the server understands. */
    private val understood: suspend (suspend (Takes) -> Unit) -> Unit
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
        understood { takes ->
            val name = book.name.takeIf { takes != Takes.Sentences }
            val chapters = book.chapters.map {
                Make.Chapter(it.sentences, it.title, it.paragraphs.takeIf { takes == Takes.Paragraphs })
            }
            web.send("PUT", "bookduet/made/$key", Make(book.title, book.author, voice, atNight, chapters, name))
        }
    }

    override suspend fun stop(key: String) {
        web.good(web.ask("POST", "bookduet/made/$key/stop"))
    }
}
