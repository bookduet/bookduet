package org.bookduet.screen.reader.book

import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.Here
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind

/** Where the reader is in the open book, on this device and on others. */
class BookPlaces internal constructor(
    private val work: Long,
    private val parts: Parts,
    private val scope: CoroutineScope,
    private val now: MutableStateFlow<BookNow>,
    private val voice: BookVoice,
    private val go: (OpenBook.To) -> Unit
) {
    /** When a server last said where the reader's other devices are. */
    val checkedAt: Flow<Long?> = parts.devices.checkedAt(work)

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
        if (voice.reads || voice.isOn.value && !spot.turned) return
        val fraction = if (spot.atEnd) 1.0 else spot.start
        parts.progress.at(
            Here(work, PlaceKind.Text, fraction, spot.cfi, now.page, now.chapter?.title, now.copy?.id, spot.turned)
        )
    }

    /** The question is asked while the reader is still where they were when the book was opened: at [mine]. */
    internal suspend fun watchOthers(mine: Place?) {
        scope.launch { parts.devices.check(work) }
        parts.places.of(work).map { furtherElsewhere(mine, it) }.distinctUntilChanged().filterNotNull()
            .collect { place -> now.update { it.copy(elsewhere = place) } }
    }

    fun goTo(place: Place) {
        stay()
        toldWayBack()
        val exact = isCfi(place.at) && place.copy == now.value.copy?.id
        go(if (exact) OpenBook.To.Cfi(place.at) else OpenBook.To.Fraction(place.fraction))
    }

    fun stay() = now.update { it.copy(elsewhere = null) }

    fun toldWayBack() = now.update { it.copy(cameFrom = null) }

    /** Where the reader is, for a way back. */
    internal fun here(): Place? = with(now.value) {
        spot?.let { Place(work, Place.ThisDevice, PlaceKind.Text, it.start, it.cfi, page, seenAt = 0, copy = copy?.id) }
    }

    /** The reader has put the book down for now. */
    internal fun rest() {
        if (!voice.reads) parts.scope.launch { parts.progress.stopped() }
    }
}
