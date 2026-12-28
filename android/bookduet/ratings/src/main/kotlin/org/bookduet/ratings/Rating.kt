package org.bookduet.ratings

import org.bookduet.library.Score
import org.bookduet.store.Connected

/** What to say where the rating of a book goes: when there is none, why. */
sealed interface Rating {
    /** [since] is when it was so, while nobody can say whether it still is. */
    data class Known(val score: Score, val since: Long? = null) : Rating

    /** Sites are being asked. */
    data object Looking : Rating

    /** Every site was asked, and nobody there rated it. */
    data object None : Rating

    /** It was never looked up, and nobody can be asked now. */
    data object Silent : Rating

    /** [server] answers only once the reader signs in to it again. */
    data class SignIn(val server: Connected) : Rating

    /** The reader wants no ratings, or hasn't said yet that sites may be asked. */
    data object Off : Rating
}
