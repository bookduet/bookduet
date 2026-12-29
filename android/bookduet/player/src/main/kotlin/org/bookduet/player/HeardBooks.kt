package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import org.bookduet.library.Aloud
import org.bookduet.library.Hearing
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voices
import org.bookduet.library.VoicesFor
import org.bookduet.library.WhySilent
import org.bookduet.player.text.Texts
import org.bookduet.store.isAudio

/** Asks the copies of a book first, and then whether there is a voice for it. */
@ContributesBinding(AppScope::class)
@Inject
class HeardBooks internal constructor(
    private val shelf: Shelf,
    private val texts: Texts,
    private val voices: Voices,
    private val sentences: SavedSentences
) : Aloud {

    private fun book(work: Long) = shelf.book(work).filterNotNull()
        .distinctUntilChanged { one, other -> one.copies == other.copies }

    override fun silence(work: Long): Flow<WhySilent?> =
        book(work).map { book -> silences(book, open = null)?.min() }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(work: Long, open: Long?): Flow<Hearing> =
        book(work).flatMapLatest { hearing(it, open) }.distinctUntilChanged()

    private fun hearing(book: ShelfBook, open: Long?): Flow<Hearing> = flow {
        if (book.hasAudio) return@flow emit(Hearing.Yes)
        silences(book, open)?.let { return@flow emit(Hearing.No(it.min())) }
        val language = book.work.language ?: return@flow emit(Hearing.Yes)
        // Nothing until it is known: a screen that knew it before goes by that.
        emitAll(voices.of(language).mapNotNull { it.hearing(book) })
    }

    /** What is saved of a server's voice is heard also while the server is away. */
    private suspend fun VoicesFor.hearing(book: ShelfBook): Hearing? {
        val isThere = onPhone.any { it.allowed } || all && onServer.any { it.source !in away }
        return when {
            isThere || sentences.hasAnyOf(book.work.id) -> Hearing.Yes
            else -> phoneSilence?.let(Hearing::No)
        }
    }

    /**
     * Why each copy is silent, or null when one isn't. The first reason counts: that of a comic says more than that of
     * a strange file.
     */
    private suspend fun silences(book: ShelfBook, open: Long?): List<WhySilent>? = book.copies.filterNot { it.isAudio }
        .map { copy -> texts.whySilent(copy, book.work.title, isHere = copy.id == open) ?: return null }
        .ifEmpty { listOf(WhySilent.Format) }
}
