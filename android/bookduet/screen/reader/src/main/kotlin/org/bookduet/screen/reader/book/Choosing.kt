package org.bookduet.screen.reader.book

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
 * The place of another device that the reader would want to go on from: they were there after they were here, and
 * further. [mine] is where this device was when the book was opened.
 */
internal fun furtherElsewhere(mine: Place?, places: List<Place>): Place? = places
    .filter { it.device != Place.ThisDevice && it.kind == PlaceKind.Text }
    .filter { it.seenAt > (mine?.seenAt ?: 0) && it.fraction - (mine?.fraction ?: 0.0) > APageOrSo }
    .maxByOrNull { it.fraction }

private const val APageOrSo = 0.004
