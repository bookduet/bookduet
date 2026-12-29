package org.bookduet.source.bookorbit

import org.bookduet.server.Say
import org.bookduet.server.Voices
import org.bookduet.sources.Ahead
import org.bookduet.sources.Narration
import org.bookduet.sources.Narration.Voice
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/**
 * Our server's own voices, and those of the speech services that its owner has added, which a server that isn't ours
 * can have too.
 */
class BookorbitNarration internal constructor(private val web: Web) : Narration {

    /** When one of the two doesn't answer, neither counts: a voice that is only silent now would seem to be gone. */
    override suspend fun voices(language: String): List<Voice> = own(language) + added(language)

    private suspend fun own(language: String): List<Voice> = try {
        web.get<Voices>("bookduet/voices").voices.filter { it.language == language }.map {
            Voice(it.id, it.name, it.language, it.about, Opened.There(web.address("bookduet/voices/${it.id}/sample")))
        }
    } catch (_: SourceProblem.NotFound) {
        emptyList()
    }

    private suspend fun added(language: String): List<Voice> = try {
        web.get<List<ServerVoice>>("tts/voices").filter { it.language.ifEmpty { it.locale }.startsWith(language) }
            .map { Voice("${it.providerId}$Of${it.id}", it.name, it.language, it.providerName.ifEmpty { null }) }
    } catch (_: SourceProblem.Broken) {
        // The owner lets only some readers use them.
        emptyList()
    }

    override suspend fun say(text: String, voice: String): ByteArray {
        if (Of !in voice) return web.bytes("bookduet/voices/$voice/say", Web.Json.encodeToString(Say(text)))
        val (service, id) = voice.split(Of, limit = 2)
        return web.bytes("tts/synthesize", Web.Json.encodeToString(Speech(text, id, service)))
    }

    override fun ahead(voice: String): Ahead? = if (Of in voice) null else BookorbitAhead(web, voice)

    private companion object {
        /** Between the service and what it calls the voice. Our own have no service. */
        const val Of = ':'
    }
}
