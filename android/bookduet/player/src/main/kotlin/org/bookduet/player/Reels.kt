package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.Inject
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.WhySilent
import org.bookduet.library.toRead
import org.bookduet.player.text.BookText
import org.bookduet.player.text.NoWords
import org.bookduet.player.text.Texts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy

/** The phone has no voice for the language of a book, or only [online] ones, which the reader doesn't allow. */
internal class NoVoice(val language: Locale, val online: Boolean) : Exception("no voice")

/** Finds what is heard when somebody reads a book. */
@Inject
internal class Reels(
    private val context: Context,
    private val recordings: Recordings,
    private val texts: Texts,
    private val speech: AllowedSpeech,
    private val voices: MachineVoices,
    private val narrations: ServerNarrations,
    private val files: NarrationFiles,
    private val scope: CoroutineScope
) {
    /** [read] is the copy the reader was in last. Throws a [SourceProblem], [NoVoice] or [NoWords]. */
    suspend fun open(book: ShelfBook, voice: Voice, read: Long?): Reel = when (voice) {
        is Voice.Narrator -> recordings.open(book.copies.first { it.id == voice.copy })
        is Voice.Server -> fromServer(book, voice)
        Voice.Phone -> spoken(book, read)
    }

    private suspend fun fromServer(book: ShelfBook, voice: Voice.Server): Reel {
        val (narrating, chapters) = narrations.chaptersOf(book, voice)
        if (chapters.isEmpty()) throw SourceProblem.Broken("no chapters")
        return FromServer(narrating, chapters, files, scope)
    }

    private suspend fun spoken(book: ShelfBook, read: Long?): Reel {
        val (copy, text) = textOf(book, read)
        val language = text.language ?: Locale.getDefault()
        val folder = context.cacheDir.resolve("spoken")
        return Spoken(text, copy.id, speech, voices.phoneVoice(language), voices.chosenOnPhone(language), folder)
    }

    /** Of the copy that the page shows too, or of the next one that has a text. */
    private suspend fun textOf(book: ShelfBook, read: Long?): Pair<Copy, BookText> {
        var problem: SourceProblem? = null
        var silent: NoWords? = null
        book.copies.toRead(last = read).forEach { copy ->
            try {
                texts.whySilent(copy, book.work.title, isHere = false)?.let { throw NoWords(it) }
                return copy to texts.of(copy, book.work.title, book.work.language)
            } catch (one: NoWords) {
                silent = silent ?: one
            } catch (one: SourceProblem) {
                problem = problem ?: one
            }
        }
        throw problem ?: silent ?: NoWords(WhySilent.Format)
    }
}
