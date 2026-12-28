package org.bookduet.ratings

import androidx.annotation.StringRes
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.bookduet.server.BookName
import org.bookduet.sources.SourceProblem

/**
 * A site whose readers rate books, and that a phone may ask by itself. Only one that lets programs in, needs no key of
 * ours and answers about one book in a few kilobytes. Any other is for our server.
 */
interface RatingSite {
    /** What our server calls it, too. */
    val id: String

    /** The same in every language. */
    val name: String

    /** Which books it knows, in a few words. */
    @get:StringRes
    val about: Int

    /** Its place among the others in a list. */
    val place: Int

    /** The most stars there. */
    val outOf: Int
    val scale: Scale

    /** How long to wait after each question. */
    val pause: Duration

    /** False while the reader has to sign in to it first. */
    val isReady: Flow<Boolean> get() = flowOf(true)

    /** Whether the reader can make it ready with this copy of the app. */
    val canBeReady: Boolean get() = true

    /** Whether it is told who asks, as the reader is signed in there. */
    val knowsReader: Boolean get() = false

    /** What its readers say of [book], in its own numbers. Null when it hasn't got it. Throws a [SourceProblem]. */
    suspend fun find(book: BookName): Rated?
}

/** [ratings] is 0 when a site has the book and nobody there rated it. */
data class Rated(val value: Double, val ratings: Int, val address: String? = null)
