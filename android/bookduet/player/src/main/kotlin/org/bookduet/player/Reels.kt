package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.Inject
import java.util.Locale
import kotlinx.coroutines.flow.map
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.player.text.NoWords
import org.bookduet.sources.SourceProblem

/** The phone has no voice for the language of a book, or only [online] ones, which the reader doesn't allow. */
internal class NoVoice(val language: Locale, val online: Boolean) : Exception("no voice")

/** Finds what is heard when somebody reads a book. */
@Inject
internal class Reels(
    private val context: Context,
    private val recordings: Recordings,
    private val texts: BookTexts,
    private val speech: AllowedSpeech,
    private val voices: MachineVoices,
    private val sentences: SavedSentences
) {
    /** [read] is the copy to read, if that is known. Throws a [SourceProblem], [NoVoice] or [NoWords]. */
    suspend fun open(book: ShelfBook, voice: Voice, read: Long?): Reel = when (voice) {
        is Voice.Narrator -> recordings.open(book.copies.first { it.id == voice.copy })
        is Voice.Server -> {
            val narrating = Narrating(voice.source, book.work.id, voice.voice)
            spoken(book, read) { sentences.of(narrating) to sentences.changes.map { sentences.of(narrating) } }
        }
        Voice.Phone -> spoken(book, read) { language ->
            PhoneSays(speech, voices.phoneVoice(language)) to
                voices.chosenOnPhone(language).map { PhoneSays(speech, it) }
        }
    }

    private suspend fun spoken(book: ShelfBook, read: Long?, by: suspend (Locale) -> Sayers): Reel {
        val (copy, text) = texts.of(book, read)
        val (first, others) = by(text.language ?: Locale.getDefault())
        return Spoken(text, copy.id, first, others, context.cacheDir.resolve("spoken"))
    }
}
