package org.bookduet.library

import org.bookduet.store.Copy
import org.bookduet.store.isAudio

/** Text formats, the one that reads best first. What isn't here comes last. */
private val BestText = listOf("epub", "fb2", "azw3", "azw", "mobi")

/** The copy to read: one that is on the phone before one that isn't, then the best format. */
val List<Copy>.toRead: Copy? get() = filter { !it.isAudio }.minWithOrNull(
    compareBy({ it.saved == null }, { copy -> BestText.indexOf(copy.format).let { if (it < 0) BestText.size else it } })
)

/** The copy to listen to: one that is on the phone before one that isn't, then the largest, which sounds best. */
val List<Copy>.toHear: Copy? get() = filter { it.isAudio }.minWithOrNull(
    compareBy<Copy> { it.saved == null }.thenByDescending { it.bytes ?: 0 }
)

/** What to fetch to have a work on the phone: one text and one audiobook, unless they are there. */
val List<Copy>.toSave: List<Copy> get() = listOfNotNull(toRead, toHear).filter { it.saved == null }
