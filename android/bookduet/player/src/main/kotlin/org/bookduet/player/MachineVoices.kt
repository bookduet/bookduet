package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bookduet.library.Choices
import org.bookduet.library.ListenChoices
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.Voices
import org.bookduet.library.VoicesFor
import org.bookduet.library.shortLanguage
import org.bookduet.sources.Narration
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Books

/** The voices of the reader's servers and of the phone, as one list for each language. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class MachineVoices internal constructor(
    private val sources: Sources,
    private val speech: AllowedSpeech,
    private val settings: Settings,
    private val books: Books,
    private val answers: Answers,
    private val samples: Samples,
    private val clock: Clock
) : Voices {

    /** What is remembered of a server's voice. Its sample isn't: the way to it holds a secret. */
    @Serializable
    private data class Known(val id: String, val name: String, val about: String?, val hasSample: Boolean)

    private val servers: Flow<Map<String, Narration>> = sources.connected.map { all ->
        all.mapNotNull { one -> sources.source(one.id)?.narration?.let { one.id to it } }.toMap()
    }

    override val fromServer: Flow<Boolean> = servers.map { it.isNotEmpty() }.distinctUntilChanged()

    override fun of(language: String): Flow<VoicesFor> {
        val short = shortLanguage(language)
        return combine(
            serverVoices(short),
            phoneVoices(short).onStart<List<ReadingVoice.OnPhone>?> { emit(null) },
            settings.of(ListenChoices.voiceFor(short)),
            settings.of(ListenChoices.Aloud)
        ) { named, onPhone, chosen, reader ->
            val onServer = named.voices
            val all = named.all && onPhone != null
            val allowed = onPhone.orEmpty().filter { it.allowed }
            val own = (onServer + allowed).find { it.id == chosen }
            val server = onServer.firstOrNull()
            val phone = allowed.firstOrNull()
            val usual = if (reader == ListenChoices.Reader.Server) server ?: phone else phone ?: server
            // Who prefers the phone needn't wait for a server.
            val sure = all || chosen == null && reader == ListenChoices.Reader.Phone && phone != null
            VoicesFor(onServer, onPhone.orEmpty(), own ?: usual.takeIf { sure }, all, named.away)
        }.distinctUntilChanged()
    }

    /** The voice of the phone to read [language] with, or any that can. Throws [NoVoice]. */
    internal suspend fun phoneVoice(language: Locale): PhoneVoice {
        val fitting = speech.voices().filter { it.language.language == language.language }
        val allowed = fitting.filter { speech.allows(it) }
        return allowed.named(settings.of(ListenChoices.voiceFor(language.language)).first()) ?: allowed.firstOrNull()
            ?: throw NoVoice(language, online = fitting.isNotEmpty())
    }

    /** The voices of the phone that the reader chooses for [language], one after the other. */
    internal fun chosenOnPhone(language: Locale): Flow<PhoneVoice> =
        settings.of(ListenChoices.voiceFor(language.language)).mapNotNull { id ->
            speech.voices().named(id)?.takeIf { speech.allows(it) }
        }

    private fun phoneVoices(language: String): Flow<List<ReadingVoice.OnPhone>> = flow {
        val fitting = speech.voices().filter { it.language.language == language }
        emitAll(
            settings.of(Choices.AiOutside).map { outside ->
                fitting.map { ReadingVoice.OnPhone(it.name, it.offline, it.offline || outside) }
            }
        )
    }

    /** The [voices] that the servers have named so far, but for those that are [away]. */
    private class Named(
        val voices: List<ReadingVoice.OnServer>,
        val all: Boolean,
        val away: Set<String> = emptySet()
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun serverVoices(language: String): Flow<Named> =
        servers.flatMapLatest { all ->
            flow {
                val lists = all.mapValues { (source, _) -> rememberedVoices(source, language) }.toMutableMap()
                emit(Named(lists.voices(), all.isEmpty()))
                val away = mutableSetOf<String>()
                all.forEach { (source, narration) ->
                    try {
                        lists[source] = narration.voices(language)
                            .map { Known(it.id, it.name, it.about, it.sample != null) }
                            .also {
                                answers.put(
                                    Answer(question(source, language), Json.encodeToString(it), clock.millis())
                                )
                            }
                    } catch (_: SourceProblem) {
                        // What is remembered will do until the server answers.
                        away += source
                    }
                }
                emit(Named(lists.voices(), all = true, away))
            }
        }

    private fun Map<String, List<Known>>.voices() = flatMap { (source, voices) ->
        voices.map { ReadingVoice.OnServer(source, it.id, it.name, it.about, it.hasSample) }
    }

    private suspend fun rememberedVoices(source: String, language: String): List<Known> =
        answers.to(question(source, language)).first()?.let { Json.decodeFromString<List<Known>>(it.body) }.orEmpty()

    override suspend fun choose(language: String, voice: ReadingVoice) =
        settings.set(ListenChoices.voiceFor(shortLanguage(language)), voice.id)

    override suspend fun choose(reader: ListenChoices.Reader) {
        settings.set(ListenChoices.Aloud, reader)
        books.languages().first().map(
            ::shortLanguage
        ).distinct().forEach { settings.set(ListenChoices.voiceFor(it), null) }
    }

    override suspend fun hear(language: String, voice: ReadingVoice) = when (voice) {
        is ReadingVoice.OnPhone -> {
            val own = speech.voices().find { it.name == voice.name } ?: throw SourceProblem.NotFound()
            try {
                samples.hear(speech, own)
            } catch (problem: CantSay) {
                throw SourceProblem.Broken("no sample", problem)
            }
        }
        is ReadingVoice.OnServer -> {
            val narration = sources.source(voice.source)?.narration ?: throw SourceProblem.NotFound()
            val sample = narration.voices(shortLanguage(language)).find { it.id == voice.voice }?.sample
            samples.hear(sample ?: throw SourceProblem.NotFound())
        }
    }
}

private fun List<PhoneVoice>.named(id: String?) = find { ReadingVoice.OnPhone(it.name, it.offline).id == id }

private fun question(source: String, language: String) = "voices?$source?$language"
