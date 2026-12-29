package org.bookduet.source.bookorbit

import org.bookduet.server.Correction
import org.bookduet.server.Readings
import org.bookduet.server.ReadingsRequest
import org.bookduet.server.Say
import org.bookduet.sources.Corrections
import org.bookduet.sources.Web

/** Words that one of our server's own voices says as the reader wants them. */
internal class BookorbitCorrections(private val web: Web, private val voice: String) : Corrections {

    override suspend fun readings(word: String, book: String): Corrections.Readings =
        web.post<ReadingsRequest, Readings>("bookduet/voices/$voice/readings", ReadingsRequest(word, book))
            .let { Corrections.Readings(it.now, it.readings) }

    override suspend fun hear(text: String, word: String, said: String, book: String): ByteArray =
        web.bytes("bookduet/voices/$voice/say", Web.Json.encodeToString(Say(text, book, Say.Said(word, said))))

    override suspend fun correct(word: String, said: String, book: Corrections.Book?) =
        web.send("PUT", "bookduet/voices/corrections", Correction(word, said, book?.name, book?.title))
}
