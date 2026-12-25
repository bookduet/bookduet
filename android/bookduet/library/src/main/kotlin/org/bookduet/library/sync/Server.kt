package org.bookduet.library.sync

import kotlin.math.abs
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.Sync
import org.bookduet.store.Copy
import org.bookduet.store.Mark
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.isAudio

/** A server that keeps what the reader does in one book: a source that has it, or our own, which knows it by name. */
internal class Server(
    /** As [org.bookduet.store.Exchanged.server]. */
    val id: String,
    /** The source it is reached through. */
    val source: String,
    /** How far its clock is ahead now, in milliseconds. */
    val ahead: () -> Long,
    val key: String,
    val sync: Sync,
    /** The book's copies that this server has the file of. None for our own server: it has a book, not a file. */
    private val files: List<Copy>,
    private val all: List<Copy>,
    val keepsPlaces: Boolean,
    val keepsTime: Boolean
) {
    private val isOurs = files.isEmpty()

    fun has(kind: PlaceKind): Boolean = isOurs || files.any { it.isAudio == (kind == PlaceKind.Audio) }

    /** Whether an exact place in [copy] is one in this server's file too. An unknown copy has the reader's trust. */
    private fun knows(copy: Long?): Boolean {
        val here = all.find { it.id == copy } ?: return true
        return isOurs || files.any { it.id == copy || it.isSameFileAs(here) }
    }

    fun takes(mark: Mark): Boolean =
        !isOurs && has(if (mark.inAudio) PlaceKind.Audio else PlaceKind.Text) && knows(mark.copy)

    /** [place] as this server can use it. Null when it says nothing there. */
    fun place(place: Place): Place? = when {
        !has(place.kind) -> null
        knows(place.copy) -> place
        place.kind == PlaceKind.Text -> place.copy(at = "")
        // Another recording. What it shares with this one is how far it is.
        else -> files.firstNotNullOfOrNull { it.minutes }?.let { place.copy(at = "${millisAt(place.fraction, it)}") }
    }

    /** The file that a place there is in. Null when the server doesn't say, and nothing shows it. */
    fun copyOf(place: RemotePlace): Long? {
        val at = place.at ?: return null
        val alike = (if (isOurs) all else files).filter { it.isAudio == (place.kind == PlaceKind.Audio) }
        if (!isOurs) return copyOf(at, place.kind)
        // Two recordings that take the same time are the same one. Two texts can't be told apart from here.
        val length = at.toLongOrNull()?.takeIf { place.fraction > 0 }?.let { it / place.fraction / Minute }
            ?: return null
        return alike.find { copy -> copy.minutes?.let { abs(it - length) <= maxOf(1.0, it * SameLength) } == true }?.id
    }

    fun copyOf(at: String, kind: PlaceKind): Long? {
        val alike = files.filter { it.isAudio == (kind == PlaceKind.Audio) }
        return (alike.takeIf { at.startsWith("epubcfi(") }?.find { it.format in Epubs } ?: alike.firstOrNull())?.id
    }

    /** How far into its recording [at] is. */
    fun fractionOf(at: String): Double? {
        val minutes = files.firstNotNullOfOrNull { copy -> copy.minutes.takeIf { copy.isAudio } } ?: return null
        return at.toLongOrNull()?.let { (it / (minutes * Minute)).coerceIn(0.0, 1.0) }
    }

    private fun Copy.isSameFileAs(other: Copy) = format == other.format && bytes != null && bytes == other.bytes

    companion object {
        private val Epubs = setOf("epub", "kepub")
        private const val Minute = 60_000.0

        /** How much the lengths of one recording may differ as two apps tell them. */
        private const val SameLength = 0.005

        fun millisAt(fraction: Double, minutes: Int): Long = (fraction * minutes * Minute).toLong()
    }
}
