package org.bookduet.library.history

import org.bookduet.sources.SourceProblem

/** A service that gives the reader's books to an app they let in. */
interface Account {
    /** What [org.bookduet.sources.Secrets] keeps the key under, as "token". */
    val secrets: String

    val signIn: SignIn

    suspend fun read(token: String): List<FoundPast>

    /** Tells it what the reader gave [book]. False when it doesn't surely have that book. */
    suspend fun rate(token: String, book: RatedBook): Boolean
}

/** [stars] are null when the reader took them back. */
data class RatedBook(
    val title: String,
    val author: String,
    val isbn: String?,
    val finished: Boolean,
    val stars: Int?
)

/** How the reader lets the app in: they type a code on a page of the service, on this screen or on another. */
interface SignIn {
    /** False in a copy of the app that the service wasn't told about. */
    val possible: Boolean

    /** [toRate] also asks to be let send ratings. */
    suspend fun begin(toRate: Boolean): Code

    /** Waits until the reader has typed [code] there. Null when it got too old, [SourceProblem.WrongLogin] for a no. */
    suspend fun finish(code: Code): Tokens?

    /** New ones for the [renew] of the old ones, which works once. */
    suspend fun renew(renew: String): Tokens

    suspend fun leave(renew: String)

    data class Code(
        val text: String,
        /** Where it is typed, and the same page with the code in it already. */
        val page: String,
        val full: String,
        val secret: String,
        val seconds: Long,
        val everySeconds: Long
    )
}

data class Tokens(val token: String, val renew: String, val seconds: Long)
