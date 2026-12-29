package org.bookduet.player

import dev.zacsweers.metro.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.ListenChoices
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.shortLanguage
import org.bookduet.player.text.localeOf
import org.bookduet.sources.SourceProblem
import org.bookduet.store.isAudio

/** Who reads. [isForNow] when it should have been the reader's server, which can't be reached. */
internal class Choice(val voice: Voice, val isForNow: Boolean = false)

/** Finds who reads a book. */
@Inject
internal class Readers(
    private val voices: MachineVoices,
    private val sentences: SavedSentences,
    private val settings: Settings
) {
    /** The voice the reader asked for, else the one of the last time, else a narrator, else a machine. */
    suspend fun of(book: ShelfBook, asked: Voice?): Choice = asked?.takeIf { it.reads(book) }?.let { Choice(it) }
        ?: settings.of(ListenChoices.voiceOf(book.work.id)).first()?.takeIf { stillReads(it, book) }?.let { Choice(it) }
        ?: book.copies.filter { it.isAudio }.minByOrNull { it.saved == null }?.let { Choice(Voice.Narrator(it.id)) }
        ?: machineFor(book)

    private suspend fun stillReads(voice: Voice, book: ShelfBook): Boolean = voice.reads(book) && when (voice) {
        is Voice.Narrator -> true
        is Voice.Server -> problemWith(voice, book) !is SourceProblem.NotFound
        Voice.Phone -> phoneSpeaks(book)
    }

    private suspend fun machineFor(book: ShelfBook): Choice {
        val chosen = voices.of(book.language()).first { it.chosen != null || it.all }.chosen
        val server = (chosen as? ReadingVoice.OnServer)?.asVoice()?.takeIf { it.reads(book) }
            ?: return Choice(Voice.Phone)
        val problem = problemWith(server, book) ?: return Choice(server)
        return when {
            problem is SourceProblem.NotFound -> Choice(Voice.Phone)
            phoneSpeaks(book) -> Choice(Voice.Phone, isForNow = true)
            else -> Choice(server)
        }
    }

    /** Whether the phone has a voice for the language, as far as anybody has said which one that is. */
    private suspend fun phoneSpeaks(book: ShelfBook): Boolean = try {
        book.work.language?.let { voices.phoneVoice(localeOf(it)) }
        true
    } catch (_: NoVoice) {
        false
    }

    /** Why the server can't be asked to read with [voice]. What is saved of the book is heard while it is away. */
    private suspend fun problemWith(voice: Voice.Server, book: ShelfBook): SourceProblem? {
        val isSaved = sentences.of(Narrating(voice.source, book.work.id, voice.voice)).hasAny()
        return try {
            val patience = if (isSaved) Moment else Duration.INFINITE
            val all = withTimeoutOrNull(patience) {
                sentences.narration(voice.source).voices(shortLanguage(book.language()))
            }
            if (all == null || all.any { it.id == voice.voice }) null else SourceProblem.NotFound()
        } catch (problem: SourceProblem) {
            problem.takeUnless { isSaved && it is SourceProblem.Unreachable }
        }
    }

    private fun Voice.reads(book: ShelfBook) = when (this) {
        is Voice.Narrator -> book.copies.any { it.id == copy }
        is Voice.Server, Voice.Phone -> book.hasText
    }

    private companion object {
        /** How long who has something to hear waits for a server that may be away. */
        val Moment = 2.seconds
    }
}
