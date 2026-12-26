package org.bookduet.library

import org.bookduet.store.Copy
import org.bookduet.store.isAudio

/** Text formats, the one that reads best first. What isn't here comes last. */
private val BestText = listOf(
    "epub", "kepub", "fb2", "fb2.zip", "fbz", "azw3", "azw", "mobi", "prc", "txt", "cbz", "pdf"
)

/**
 * The copies to read, in the order to try them: those on the phone before those that aren't, then the best format.
 * [last] is the one that was read last, which comes first. The page and the voice both go by this, to be in the same.
 */
fun List<Copy>.toRead(last: Long?): List<Copy> = filter { !it.isAudio }.sortedWith(
    compareBy(
        { it.id != last },
        { it.saved == null },
        { copy -> BestText.indexOf(copy.format).let { if (it < 0) BestText.size else it } },
        { it.id }
    )
)

val List<Copy>.toRead: Copy? get() = toRead(last = null).firstOrNull()

/** The copy to listen to: one that is on the phone before one that isn't, then the largest, which sounds best. */
val List<Copy>.toHear: Copy? get() = filter { it.isAudio }.minWithOrNull(
    compareBy<Copy> { it.saved == null }.thenByDescending { it.bytes ?: 0 }
)

/** What to fetch to have a work on the phone: one text and one audiobook, unless they are there. */
val List<Copy>.toSave: List<Copy> get() = listOfNotNull(toRead, toHear).filter { it.saved == null }
