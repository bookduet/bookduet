package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.SaidWord
import org.bookduet.library.SaidWords
import org.bookduet.library.Voice
import org.bookduet.player.text.OneWord
import org.bookduet.player.text.at
import org.bookduet.player.text.places
import org.bookduet.sources.Corrections
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem

/** Has the reader's server say a word otherwise, and brings what the phone has of it anew. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class ServerWords internal constructor(
    private val context: Context,
    private val sentences: SavedSentences,
    private val looked: LookedAt,
    private val anew: SaidAnew,
    private val samples: Samples,
    private val scope: CoroutineScope
) : SaidWords {

    override suspend fun canLearn(voice: Voice): Boolean = try {
        voice is Voice.Server && sentences.narration(voice.source).corrections(voice.voice) != null
    } catch (_: SourceProblem) {
        false
    }

    override suspend fun of(work: Long, voice: Voice.Server, word: String): SaidWord =
        correctionsOf(voice).readings(word, sentences.nameOf(work)).let { SaidWord(it.now, it.others) }

    override suspend fun hear(work: Long, voice: Voice.Server, word: String, said: String, place: String) {
        val sound = correctionsOf(voice).hear(sentenceWith(work, word, place), word, said, sentences.nameOf(work))
        val file = context.cacheDir.resolve("tried.sound")
        withContext(Dispatchers.IO) { file.writeBytes(sound) }
        samples.hear(Opened.Here(file.path))
    }

    /** The word alone when it is in no sentence, as when the page divides its text otherwise. */
    private suspend fun sentenceWith(work: Long, word: String, place: String): String {
        val all = looked.readOf(work)?.text?.chapters.orEmpty().flatMap { it.sentences }
        val one = OneWord(word)
        return (all.places().at(place)?.let(all::get)?.takeIf { it in one } ?: all.find { it in one })?.text ?: word
    }

    /** Once the server knows it, the phone has to know it too, also when the reader has gone on meanwhile. */
    override suspend fun change(work: Long, voice: Voice.Server, word: String, said: String, inAll: Boolean) {
        val changing = scope.async {
            correctionsOf(voice).correct(word, said, if (inAll) null else sentences.bookOf(work))
            anew.bring(work, voice.source, word)
            sentences.tellChange()
            if (inAll) scope.launch { (sentences.works() - work).forEach { anew.bring(it, voice.source, word) } }
        }
        withContext(NonCancellable) { changing.await() }
    }

    private suspend fun correctionsOf(voice: Voice.Server): Corrections =
        sentences.narration(voice.source).corrections(voice.voice) ?: throw SourceProblem.NotFound()
}
