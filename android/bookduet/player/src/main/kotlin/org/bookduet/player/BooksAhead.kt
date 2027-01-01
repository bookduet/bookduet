package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import org.bookduet.library.Narrated
import org.bookduet.player.text.BookText
import org.bookduet.player.text.TextChapter
import org.bookduet.sources.Ahead
import org.bookduet.sources.SourceProblem

/** Has servers read whole books ahead, and says how far they are. */
@SingleIn(AppScope::class)
@Inject
internal class BooksAhead(private val sentences: SavedSentences) {
    /** [made] of each chapter, from 0 to 1, or nothing when none was asked for. */
    data class Told(val state: Narrated.Ahead, val made: List<Double> = emptyList()) {
        val goesOn get() = state in GoOn
    }

    /** Counts what the reader changed: that is seen at once. */
    private val changes = MutableStateFlow(0)

    /** What was told last of each book, by its key: it is shown until the server has said more. */
    private val last = ConcurrentHashMap<String, Told>()

    /** Asks the server again and again as long as it makes something, and not at all unless it [isThere]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun of(narrating: Narrating, text: BookText, isThere: Boolean): Flow<Told> = flow {
        val key = keyOf(narrating, text)
        val ahead = aheadOf(narrating) ?: return@flow emit(Never)
        emit(last[key] ?: Told(Narrated.Ahead.Unknown))
        if (isThere) emitAll(changes.flatMapLatest { ahead.told(key) })
    }.distinctUntilChanged()

    private fun Ahead.told(key: String): Flow<Told> = flow {
        var goesOn = true
        while (goesOn) {
            goesOn = try {
                now(key).also { emit(it) }.goesOn
            } catch (_: SourceProblem.WrongLogin) {
                // The reader has to sign in, and then everything is asked again.
                false
            } catch (_: SourceProblem) {
                true
            }
            if (goesOn) delay(Pause)
        }
    }

    /** How far it is now, or null when the server doesn't say. */
    suspend fun now(narrating: Narrating, text: BookText): Told? = try {
        sentences.narration(narrating.source).ahead(narrating.voice)?.now(keyOf(narrating, text)) ?: Never
    } catch (_: SourceProblem.NotFound) {
        // The reader has taken this server away.
        Never
    } catch (_: SourceProblem) {
        null
    }

    private suspend fun Ahead.now(key: String): Told = try {
        of(key).told()
    } catch (_: SourceProblem.NotFound) {
        Never
    }.also { last[key] = it }

    suspend fun make(narrating: Narrating, title: String, author: String, text: BookText, atNight: Boolean) {
        val chapters = text.chapters.map { chapter ->
            Ahead.Chapter(chapter.title, chapter.sentences.map { it.text }, chapter.paragraphs())
        }
        val name = sentences.nameOf(narrating.work)
        change(narrating) { it.make(keyOf(narrating, text), Ahead.Book(name, title, author, chapters), atNight) }
    }

    suspend fun stop(narrating: Narrating, text: BookText) =
        change(narrating) { it.stop(keyOf(narrating, text)) }

    private suspend fun change(narrating: Narrating, what: suspend (Ahead) -> Unit) {
        try {
            sentences.narration(narrating.source).ahead(narrating.voice)?.let { what(it) }
        } finally {
            // Also when only the answer was lost.
            changes.update { it + 1 }
        }
    }

    private suspend fun aheadOf(narrating: Narrating): Ahead? = try {
        sentences.narration(narrating.source).ahead(narrating.voice)
    } catch (_: SourceProblem) {
        null
    }

    private fun Ahead.Progress?.told() = when (this?.state) {
        null -> Told(Narrated.Ahead.No)
        Ahead.State.Stopped -> Told(Narrated.Ahead.No, made)
        Ahead.State.Waiting -> Told(if (atNight) Narrated.Ahead.AtNight else Narrated.Ahead.Waiting, made)
        Ahead.State.Making -> Told(Narrated.Ahead.Making, made)
        Ahead.State.Ready -> Told(Narrated.Ahead.Ready, made)
    }

    private companion object {
        val Pause = 3.seconds
        val Never = Told(Narrated.Ahead.Never)
        val GoOn = setOf(Narrated.Ahead.AtNight, Narrated.Ahead.Waiting, Narrated.Ahead.Making)

        fun keyOf(narrating: Narrating, text: BookText) = keyOf(narrating.voice, text.chapters)
    }
}

/** Another text, or the same one divided in another way, is another book for the server, which makes the same names. */
internal fun keyOf(voice: String, chapters: List<TextChapter>): String = SavedSentences.nameOf(
    chapters.joinToString("\n\n", voice + "\n\n") { chapter ->
        chapter.title.orEmpty() + "\n" + chapter.sentences.joinToString("\n") { it.text }
    }
)
