package org.bookduet.screen.reader.book

import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.Here
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** Where the reader is in the open book, on this device and on others. */
@Suppress("TooManyFunctions") // What the reader does about the other devices, and how each is kept.
class BookPlaces internal constructor(
    private val work: Long,
    private val parts: Parts,
    private val scope: CoroutineScope,
    private val now: MutableStateFlow<BookNow>,
    private val book: OpenBook
) {
    /** When a server last said where the reader's other devices are. */
    val checkedAt: Flow<Long?> = parts.devices.checkedAt(work)

    /** What the reader has answered about, as the database will know in a moment. */
    private val answered = mutableSetOf<Triple<String, PlaceKind, Double>>()

    fun today(): ZonedDateTime = ZonedDateTime.now(parts.clock)

    internal suspend fun mine(): Place? =
        parts.places.of(work).first().find { it.kind == PlaceKind.Text && it.device == Place.ThisDevice }

    /** Each place is kept as soon as the page has moved there: the app may be gone the next moment. */
    internal suspend fun keep() = now.map { if (it.elsewhere == null) it.copy(book = null) else null }
        .distinctUntilChanged { a, b -> a?.spot?.cfi == b?.spot?.cfi && a?.length == b?.length }
        .collect { it?.let { now -> keep(now) } }

    private suspend fun keep(now: BookNow) {
        val spot = now.spot ?: return
        // A voice keeps the place itself, more exactly.
        if (book.voice.reads || book.voice.isOn.value && !spot.turned) return
        val fraction = if (spot.atEnd) 1.0 else spot.start
        parts.progress.at(
            Here(work, PlaceKind.Text, fraction, spot.cfi, now.page, now.chapter?.title, now.copy?.id, spot.turned)
        )
    }

    /** The question is asked while the reader is still where they were when the book was opened: at [mine]. */
    internal suspend fun watchOthers(mine: Place?) = coroutineScope {
        scope.launch { parts.devices.check(work) }
        launch { watchAnswer() }
        parts.places.of(work).map { all ->
            // Who goes back a few chapters doesn't want to hear of places they had passed.
            furtherElsewhere(mine, all).also { if (it == null) parts.places.answered(work) }
        }.filterNotNull().distinctUntilChangedBy { it.step() }
            // The answer may come late: with the connection, when the reader has read on.
            .filter { it.step() !in answered && it.isBeyond(now.value.spot?.start ?: 0.0) }
            .collect { place -> now.update { it.copy(elsewhere = place) } }
    }

    /** The question goes when the reader chooses, and when they simply read on. A book that is closed answers none. */
    private suspend fun watchAnswer() {
        var asked: Place? = null
        now.map { it.elsewhere }.distinctUntilChanged().collect { place ->
            if (place == null) asked?.let { remember(listOf(it)) }
            asked = place
        }
    }

    private fun remember(others: List<Place>) {
        answered += others.map { it.step() }
        parts.scope.launch { parts.places.answered(work) }
    }

    fun goTo(place: Place) {
        scope.launch { book.leap(book.find(place)) }
    }

    /** The reader has looked at all [others] and chosen where to go on: there is nothing left to ask about them. */
    fun choseAmong(others: List<Place>) {
        remember(others)
        stay()
    }

    fun stay() = now.update { it.copy(elsewhere = null) }

    /** Where the reader is, for a way back. */
    internal fun here(): Place? = with(now.value) {
        spot?.let { Place(work, Place.ThisDevice, PlaceKind.Text, it.start, it.cfi, page, seenAt = 0, copy = copy?.id) }
    }

    /** The reader has put the book down for now. */
    internal fun rest() {
        if (!book.voice.reads) parts.scope.launch { parts.progress.stopped(work) }
    }
}
