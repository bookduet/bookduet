package org.bookduet.source.bookorbit

import org.bookduet.server.Say
import org.bookduet.server.Voices
import org.bookduet.sources.Ahead
import org.bookduet.sources.Corrections
import org.bookduet.sources.Narration
import org.bookduet.sources.Narration.Placed
import org.bookduet.sources.Narration.Voice
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/**
 * Our server's own voices, and those of the speech services that its owner has added, which a server that isn't ours
 * can have too.
 */
class BookorbitNarration internal constructor(private val web: Web) : Narration {

    /** What a server understands. An older one refuses a question with more than that. */
    internal enum class Takes { Paragraphs, Books, Sentences }

    /** Null until it was asked. */
    @Volatile private var takes: Takes? = null

    /** When one of the two doesn't answer, neither counts: a voice that is only silent now would seem to be gone. */
    override suspend fun voices(language: String): List<Voice> = own(language) + added(language)

    private suspend fun own(language: String): List<Voice> = try {
        ours().filter { it.language == language }.map {
            Voice(it.id, it.name, it.language, it.about, Opened.There(web.address("bookduet/voices/${it.id}/sample")))
        }
    } catch (_: SourceProblem.NotFound) {
        emptyList()
    }

    private suspend fun ours() = web.get<Voices>("bookduet/voices").also {
        takes = if (it.joins) Takes.Paragraphs else if (it.learns) Takes.Books else Takes.Sentences
    }.voices

    private suspend fun learns(): Boolean {
        if (takes == null) ours()
        return takes != Takes.Sentences
    }

    /**
     * [ask] is told what the server understands. As long as nobody knows, everything is tried, and then less: the
     * voices may be silent while what they have made can be heard.
     */
    private suspend fun <T> understood(ask: suspend (Takes) -> T): T {
        takes?.let { return ask(it) }
        try {
            return ask(Takes.Paragraphs)
        } catch (problem: SourceProblem.Broken) {
            if (problem.code != Refused) throw problem
        }
        return try {
            ask(Takes.Books).also { takes = Takes.Books }
        } catch (problem: SourceProblem.Broken) {
            if (problem.code != Refused) throw problem
            ask(Takes.Sentences).also { takes = Takes.Sentences }
        }
    }

    private suspend fun added(language: String): List<Voice> = try {
        web.get<List<ServerVoice>>("tts/voices").filter { it.language.ifEmpty { it.locale }.startsWith(language) }
            .map { Voice("${it.providerId}$Of${it.id}", it.name, it.language, it.providerName.ifEmpty { null }) }
    } catch (_: SourceProblem.Broken) {
        // The owner lets only some readers use them.
        emptyList()
    }

    override suspend fun say(sentence: Placed, voice: String, book: String): ByteArray {
        if (Of !in voice) {
            return understood { takes ->
                val said = when (takes) {
                    Takes.Paragraphs -> sentence.run { Say(text, book, null, paragraph, at, next) }
                    Takes.Books -> Say(sentence.text, book)
                    Takes.Sentences -> Say(sentence.text)
                }
                web.bytes("bookduet/voices/$voice/say", Web.Json.encodeToString(said))
            }
        }
        val (service, id) = voice.split(Of, limit = 2)
        return web.bytes("tts/synthesize", Web.Json.encodeToString(Speech(sentence.text, id, service)))
    }

    override fun ahead(voice: String): Ahead? = if (Of in voice) null else BookorbitAhead(web, voice) { understood(it) }

    override suspend fun corrections(voice: String): Corrections? =
        if (Of in voice || !learns()) null else BookorbitCorrections(web, voice)

    private companion object {
        /** Between the service and what it calls the voice. Our own have no service. */
        const val Of = ':'
        const val Refused = 400
    }
}
