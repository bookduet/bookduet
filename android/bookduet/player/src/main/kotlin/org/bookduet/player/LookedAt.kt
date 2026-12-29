package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlinx.coroutines.flow.first
import org.bookduet.library.ListenChoices
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.player.text.BookText
import org.bookduet.player.text.NoWords
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy

/** Which text and which voice of a server a book is read with. */
@SingleIn(AppScope::class)
@Inject
internal class LookedAt(
    private val shelf: Shelf,
    private val texts: BookTexts,
    private val voices: MachineVoices,
    private val settings: Settings
) {
    class Read(val work: Long, val copy: Copy, val text: BookText)

    /** The last book that was looked at: what is asked for next is of that one, also when its server is away. */
    @Volatile private var last: Read? = null

    /** Throws when nothing of [book] can be read now. */
    suspend fun at(book: ShelfBook): Read =
        texts.of(book).let { (copy, text) -> Read(book.work.id, copy, text) }.also { last = it }

    /** The text of this very [copy], or null when it can't be read now. */
    suspend fun copyOf(book: ShelfBook, copy: Long): Read? = last?.takeIf { it.copy.id == copy } ?: try {
        texts.of(book, read = copy).takeIf { it.first.id == copy }?.let { (own, text) -> Read(book.work.id, own, text) }
    } catch (_: SourceProblem) {
        null
    } catch (_: NoWords) {
        null
    }

    /** What the reader sees of [work], or null when nothing of it can be read now. */
    suspend fun readOf(work: Long): Read? = try {
        of(work)
    } catch (_: SourceProblem) {
        null
    }

    /** The same, but it throws when a source doesn't give the text. */
    suspend fun of(work: Long): Read? = last?.takeIf { it.work == work } ?: try {
        shelf.book(work).first()?.let { at(it) }
    } catch (_: NoWords) {
        null
    }

    /** The text of [work] while the reader looks at another one. Null when it can't be read now. */
    suspend fun asideOf(work: Long): Read? = last?.takeIf { it.work == work } ?: try {
        shelf.book(work).first()?.let { texts.of(it) }?.let { (copy, text) -> Read(work, copy, text) }
    } catch (_: SourceProblem) {
        null
    } catch (_: NoWords) {
        null
    }

    /** The voices of the server [source] that could have read [work]. */
    suspend fun voicesOf(work: Long, source: String): List<Narrating> {
        val book = shelf.book(work).first() ?: return emptyList()
        val known = voices.of(book.language()).first { it.onServer.isNotEmpty() || it.all }
        return known.onServer.filter { it.source == source }.map { Narrating(source, work, it.voice) }
    }

    suspend fun narratingOf(work: Long): Narrating? {
        val book = shelf.book(work).first() ?: return null
        val known = voices.of(book.language()).first { it.onServer.isNotEmpty() || it.all }
        val voice = known.onServerAfter(settings.of(ListenChoices.voiceOf(work)).first()) ?: return null
        return Narrating(voice.source, work, voice.voice)
    }
}

internal fun ShelfBook.language(): String = work.language ?: Locale.getDefault().language
