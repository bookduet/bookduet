package org.bookduet.player

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.library.ListenChoices
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.player.text.localeOf
import org.bookduet.sources.SourceProblem
import org.bookduet.store.isAudio

/** Who reads. [isForNow] when it should have been the reader's server, which can't be reached. */
internal class Choice(val voice: Voice, val isForNow: Boolean = false)

/** Finds who reads a book. */
@Inject
internal class Readers(
    private val voices: MachineVoices,
    private val narrations: ServerNarrations,
    private val settings: Settings
) {
    /** The voice the reader asked for, else the one of the last time, else a narrator, else a machine. */
    suspend fun of(book: ShelfBook, asked: Voice?): Choice = asked?.takeIf { it.reads(book) }?.let { Choice(it) }
        ?: settings.of(ListenChoices.voiceOf(book.work.id)).first()?.takeIf { stillReads(it, book) }?.let { Choice(it) }
        ?: book.copies.filter { it.isAudio }.minByOrNull { it.saved == null }?.let { Choice(Voice.Narrator(it.id)) }
        ?: machineFor(book)

    /** A server may read some formats only, and says so when it is asked for the chapters. */
    private suspend fun stillReads(voice: Voice, book: ShelfBook): Boolean = voice.reads(book) && when (voice) {
        is Voice.Narrator -> true
        is Voice.Server -> problemWith(book, voice) !is SourceProblem.NotFound
        Voice.Phone -> phoneSpeaks(book)
    }

    private suspend fun machineFor(book: ShelfBook): Choice {
        val chosen = voices.of(book.language()).first { it.chosen != null || it.all }.chosen
        val server = (chosen as? ReadingVoice.OnServer)?.asVoice()?.takeIf { it.reads(book) }
            ?: return Choice(Voice.Phone)
        val problem = problemWith(book, server) ?: return Choice(server)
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

    private suspend fun problemWith(book: ShelfBook, voice: Voice): SourceProblem? = try {
        if (voice is Voice.Server) narrations.chaptersOf(book, voice)
        null
    } catch (problem: SourceProblem) {
        problem
    }

    private fun Voice.reads(book: ShelfBook) = when (this) {
        is Voice.Narrator -> book.copies.any { it.id == copy }
        is Voice.Server -> book.keyIn(source) != null
        Voice.Phone -> book.hasText
    }
}
