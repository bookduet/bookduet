package org.bookduet.screen.reader.book

import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Progress
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.isAudio

/** The formats the page shows best, the best first. */
private val Best = listOf("epub", "kepub", "fb2", "azw3", "azw", "mobi", "prc", "txt", "cbz", "pdf")

/** The copy to read: the [wish], or else one on the phone, in the format that is shown best. Null for no text. */
internal fun copyToRead(copies: List<Copy>, wish: Long?): Copy? {
    val texts = copies.filterNot { it.isAudio }
    return texts.find { it.id == wish } ?: texts.minWithOrNull(
        compareBy({ it.saved == null }, { Best.indexOf(it.format).takeIf { at -> at >= 0 } ?: Best.size }, { it.id })
    )
}

/**
 * The place of another device that the reader would want to go on from: one further than here, which they haven't been
 * asked about. When they were there says nothing: this book may have been opened here since, without a connection.
 * [mine] is where this device was when the book was opened.
 */
internal fun furtherElsewhere(mine: Place?, places: List<Place>): Place? {
    val further = places.filter { it.device != Place.ThisDevice && !it.answered }
        .filter { it.isBeyond(mine?.fraction ?: 0.0) }
    val farthest = further.maxByOrNull { it.fraction } ?: return null
    // What was heard there may be known to the word in the text as well.
    return further.find { it.kind == PlaceKind.Text && it.isTwinOf(farthest) } ?: farthest
}

/** Whether both are the same step of the reader's on another device: its ear and its eye. */
internal fun Place.isTwinOf(other: Place) = device == other.device && abs(seenAt - other.seenAt) <= SameMoment

/** What the reader is asked about. When the same place is told again, its time may be a little different. */
internal fun Place.step() = Triple(device, kind, fraction)

/** Whether it is worth going there from [fraction]. How far a recording is, is only about how far the text is. */
internal fun Place.isBeyond(fraction: Double) =
    this.fraction - fraction > if (kind == PlaceKind.Audio) AFewPages else APageOrSo

/** Where [place] is in the open book: exactly, when it is a place in this copy. Else its chapter, and how far it is. */
internal suspend fun OpenBook.find(place: Place): OpenBook.To {
    val now = state.value
    if (place.kind == PlaceKind.Audio) {
        return OpenBook.To.Fraction(now.chapters.within(place.chapter, place.fraction))
    }
    val exact = isCfi(place.at) && (place.copy == now.copy?.id || place.copy == null && isHere(place))
    return if (exact) OpenBook.To.Cfi(place.at) else OpenBook.To.Fraction(place.fraction)
}

/** The exact spot of [place], one of this phone's own, unless it is of another copy than [copy]. */
internal fun exact(place: Place?, copy: Copy?): String? =
    place?.at?.takeIf { isCfi(it) && (place.copy == null || place.copy == copy?.id) }

/** Our server doesn't say which file a place is in. In the same one it is as far as that device says. */
private suspend fun OpenBook.isHere(place: Place): Boolean {
    if (state.value.stage != BookNow.Stage.Open) return false
    val at = withTimeoutOrNull(Patience) { where(listOf(place.at)) }?.get(place.at) ?: return false
    return abs(at - place.fraction) < Progress.SamePage
}

private const val APageOrSo = 0.004
private const val AFewPages = 0.02
private const val SameMoment = 5_000L
private const val Patience = 1_000L
