package org.bookduet.library

/**
 * How a server's voice says a word [now], and the [others] to choose from. An acute accent after a vowel is the
 * stress.
 */
data class SaidWord(val now: String, val others: List<String>)

/**
 * Words that the reader wants to hear said otherwise. Everything here throws a [org.bookduet.sources.SourceProblem]
 * when the server can't be asked, and its `NotFound` when it hasn't got the voice any more.
 */
interface SaidWords {
    /** Whether [voice] can learn how a word is said. */
    suspend fun canLearn(voice: Voice): Boolean

    suspend fun of(work: Long, voice: Voice.Server, word: String): SaidWord

    /** Says the sentence at [place] with [word] as it is [said]. */
    suspend fun hear(work: Long, voice: Voice.Server, word: String, said: String, place: String)

    /** From now on, in [work] or [inAll] books. What of it is on the phone comes anew. */
    suspend fun change(work: Long, voice: Voice.Server, word: String, said: String, inAll: Boolean)
}
