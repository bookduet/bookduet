package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.bookduet.library.Aloud
import org.bookduet.library.Hearing
import org.bookduet.library.Narrations
import org.bookduet.library.Shelf
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voices
import org.bookduet.library.WhySilent
import org.bookduet.player.text.Texts
import org.bookduet.sources.SourceProblem
import org.bookduet.store.isAudio

/** Asks the copies of a book first, and a server only when none of them will do. */
@ContributesBinding(AppScope::class)
@Inject
class HeardBooks internal constructor(
    private val shelf: Shelf,
    private val texts: Texts,
    private val narrations: Narrations,
    private val voices: Voices
) : Aloud {

    private fun book(work: Long) = shelf.book(work).filterNotNull()
        .distinctUntilChanged { one, other -> one.copies == other.copies }

    override fun silence(work: Long): Flow<WhySilent?> =
        book(work).map { book -> silences(book, open = null)?.min() }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun of(work: Long, open: Long?): Flow<Hearing> =
        book(work).flatMapLatest { hearing(it, open) }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun hearing(book: ShelfBook, open: Long?): Flow<Hearing> = flow {
        if (book.hasAudio) return@flow emit(Hearing.Yes)
        val all = silences(book, open)
        if (all == null) {
            val language = book.work.language ?: return@flow emit(Hearing.Yes)
            // Nothing until it is known: a screen that knew it before goes by that.
            val voiceless = voices.of(language).filter { it.all || it.onPhone.any { one -> one.allowed } }
                .map { it.phoneSilence }.distinctUntilChanged()
            emitAll(
                voiceless.flatMapLatest { if (it == null) flowOf(Hearing.Yes) else byServer(book, it, Hearing.Yes) }
            )
        } else {
            emit(Hearing.No(all.min()))
            if (all.any { it in OfThisPhone }) emitAll(byServer(book, all.min(), Hearing.OnServer))
        }
    }

    /** As [then] when a server has a voice for the book, else the reason [why] the phone can't read it. */
    private fun byServer(book: ShelfBook, why: WhySilent, then: Hearing): Flow<Hearing> =
        narrations.of(book.work.id).map { if (it == null) Hearing.No(why) else then }
            .catch { if (it is SourceProblem) emit(Hearing.No(why)) else throw it }

    /**
     * Why each copy is silent, or null when one isn't. The first reason counts: that of a comic says more than that of
     * a strange file.
     */
    private suspend fun silences(book: ShelfBook, open: Long?): List<WhySilent>? = book.copies.filterNot { it.isAudio }
        .map { copy -> texts.whySilent(copy, book.work.title, isHere = copy.id == open) ?: return null }
        .ifEmpty { listOf(WhySilent.Format) }

    private companion object {
        /** What a server may do better. The other reasons are about the book itself, wherever it is. */
        val OfThisPhone = setOf(WhySilent.OldAndroid, WhySilent.Damaged, WhySilent.Format)
    }
}
