package org.bookduet.screen.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.bookduet.library.Listening
import org.bookduet.library.SaidWord
import org.bookduet.library.SaidWords
import org.bookduet.library.Voice
import org.bookduet.screen.reader.book.BookVoice
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.sources.SourceProblem

/** What E18 asks for. */
interface SaidWrongTaps {
    fun ask()
    fun hear(said: String)
    fun keep(said: String, inAll: Boolean)
}

/** A word that a server's voice says wrong, and how the reader wants it. */
class SaidWrong internal constructor(
    private val work: Long,
    private val words: SaidWords,
    private val voice: BookVoice,
    private val listening: Listening,
    private val scope: CoroutineScope
) : SaidWrongTaps {
    enum class Problem { NoAnswer, SignedOut, NoVoice, Other }

    /** What the server is doing. */
    enum class Doing { Asking, Saying, Keeping }

    /** [known] is null until the server says it. */
    data class Asked(
        val word: String,
        val place: String,
        val by: Voice.Server,
        val known: SaidWord? = null,
        val problem: Problem? = null,
        val doing: Doing? = null
    )

    /** The selected word, if the voice that reads now can learn it. */
    var offered by mutableStateOf<Asked?>(null)
        private set

    /** The one that the reader corrects. */
    var asked by mutableStateOf<Asked?>(null)
        private set

    private var offering: Job? = null
    private var job: Job? = null

    /** Whether the voice was stopped for this. */
    private var wasHeard = false

    /** What couldn't be kept while the reader corrects another word: they hear of it after that. */
    private var unkept: Asked? = null

    internal fun selected(words: FromPage.Selected?) {
        offering?.cancel()
        val by = voice.playing.value?.voice as? Voice.Server
        val word = words?.text?.let(::wordIn)?.takeIf { voice.isOn.value }
        val offer = if (by != null && word != null) Asked(word, words.cfi, by) else null
        // No other action in its place for a moment, when the reader selects one word more.
        if (offer == null || offered?.by != by) offered = null
        if (offer != null) {
            offering = scope.launch { offered = offer.takeIf { this@SaidWrong.words.canLearn(offer.by) } }
        }
    }

    /** The book is silent meanwhile. */
    fun open() {
        asked = offered ?: return
        wasHeard = false
        silence()
        ask()
    }

    private fun silence() {
        if (voice.playing.value?.paused != false) return
        wasHeard = true
        listening.pause()
    }

    override fun ask() = trying(Doing.Asking) { now ->
        asked = now.copy(known = words.of(work, now.by, now.word))
    }

    override fun hear(said: String) = trying(Doing.Saying) { now ->
        // It is heard when the sheet came back because a word wasn't kept.
        silence()
        words.hear(work, now.by, now.word, said, now.place)
    }

    /** The book goes on with that very sentence, unless it does so already. */
    override fun keep(said: String, inAll: Boolean) = trying(Doing.Keeping) { now ->
        words.change(work, now.by, now.word, said, inAll)
        currentCoroutineContext().ensureActive()
        // The sheet is closed, or shows another word.
        if (asked?.doing != Doing.Keeping) return@trying
        asked = nextUnkept()
        if (asked == null && wasHeard) voice.readFrom(now.place)
    }

    /** The book goes on at once. What is being kept is kept all the same. */
    fun leave() {
        val left = asked ?: return
        if (left.doing != Doing.Keeping) job?.cancel()
        asked = nextUnkept()
        if (asked != null) return
        if (wasHeard) listening.resume()
        // Should the sheet come back because the word wasn't kept, the book isn't silent for it.
        wasHeard = false
    }

    private fun nextUnkept() = unkept.also { unkept = null }

    private fun trying(doing: Doing, what: suspend (Asked) -> Unit) {
        val now = asked?.takeIf { it.doing != Doing.Keeping }?.copy(problem = null) ?: return
        asked = now.copy(doing = doing)
        job?.cancel()
        job = scope.launch {
            try {
                what(now)
                asked = asked?.copy(doing = null)
            } catch (problem: SourceProblem) {
                tell(now.copy(problem = kindOf(problem)), doing)
            } catch (_: IOException) {
                tell(now.copy(problem = Problem.Other), doing)
            }
        }
    }

    private suspend fun tell(failed: Asked, doing: Doing) {
        when {
            currentCoroutineContext().isActive -> asked = failed
            // Nobody waits for the answer any more.
            doing != Doing.Keeping -> Unit
            asked == null -> asked = failed
            else -> unkept = failed
        }
    }
}

private fun kindOf(problem: SourceProblem) = when (problem) {
    is SourceProblem.Unreachable -> SaidWrong.Problem.NoAnswer
    is SourceProblem.WrongLogin -> SaidWrong.Problem.SignedOut
    is SourceProblem.NotFound -> SaidWrong.Problem.NoVoice
    else -> SaidWrong.Problem.Other
}

/** What of the selected [text] a voice could learn: a word or a few, without the marks around them. */
internal fun wordIn(text: String): String? = text.replace(SoftHyphen, "")
    .trim { !it.isLetterOrDigit() && it.category !in Marks }
    .takeIf { it.length in 1..LongestWord && it.count(Char::isWhitespace) < MostWords }

private val Marks = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

/** Where a word may be divided at the end of a line. Nobody says it. */
private const val SoftHyphen = "\u00AD"
private const val LongestWord = 100
private const val MostWords = 5
