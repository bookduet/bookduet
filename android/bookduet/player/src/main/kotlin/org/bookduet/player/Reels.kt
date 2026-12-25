package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.Inject
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import org.bookduet.library.ListenChoices
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Settings
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.canBeSaid
import org.bookduet.player.text.Texts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.isAudio

/** The phone has no voice for the language of a book, or only [online] ones, which the reader doesn't allow. */
internal class NoVoice(val language: Locale, val online: Boolean) : Exception("no voice")

/** Finds who reads a book, and what is heard when they do. */
@Inject
internal class Reels(
    private val context: Context,
    private val recordings: Recordings,
    private val texts: Texts,
    private val speech: AllowedSpeech,
    private val voices: MachineVoices,
    private val narrations: ServerNarrations,
    private val files: NarrationFiles,
    private val settings: Settings,
    private val scope: CoroutineScope
) {
    /** The voice the reader asked for, else the one of the last time, else a narrator, else a machine. */
    suspend fun voiceFor(book: ShelfBook, asked: Voice?): Voice =
        listOf(asked, settings.of(ListenChoices.voiceOf(book.work.id)).first()).firstOrNull { it.reads(book) }
            ?: book.copies.filter { it.isAudio }.minByOrNull { it.saved == null }?.let { Voice.Narrator(it.id) }
            ?: (voices.of(book.language()).first { it.chosen != null || it.all }.chosen as? ReadingVoice.OnServer)
                ?.asVoice()?.takeIf { it.reads(book) }
            ?: Voice.Phone

    private fun Voice?.reads(book: ShelfBook) = when (this) {
        is Voice.Narrator -> book.copies.any { it.id == copy }
        is Voice.Server -> book.keyIn(source) != null
        Voice.Phone -> book.hasText
        null -> false
    }

    /** Throws a [SourceProblem], [NoVoice] or [NoText]. */
    suspend fun open(book: ShelfBook, voice: Voice): Reel = when (voice) {
        is Voice.Narrator -> recordings.open(book.copies.first { it.id == voice.copy })
        is Voice.Server -> fromServer(book, voice)
        Voice.Phone -> spoken(book)
    }

    private suspend fun fromServer(book: ShelfBook, voice: Voice.Server): Reel {
        val narrating = Narrating(voice.source, book.keyIn(voice.source) ?: throw SourceProblem.NotFound(), voice.voice)
        val chapters = narrations.chapters(narrating).first()
        if (chapters.isEmpty()) throw SourceProblem.Broken("no chapters")
        return FromServer(narrating, chapters, files, scope)
    }

    private suspend fun spoken(book: ShelfBook): Reel {
        val copy = book.copies.toSay() ?: throw NoText()
        val text = texts.of(copy, book.work.language)
        val language = text.language ?: Locale.getDefault()
        val folder = context.cacheDir.resolve("spoken")
        return Spoken(text, copy.id, speech, voices.phoneVoice(language), voices.chosenOnPhone(language), folder)
    }

    private fun List<Copy>.toSay() =
        filter { it.canBeSaid }.minWithOrNull(compareBy({ it.saved == null }, { it.format != "epub" }))
}
