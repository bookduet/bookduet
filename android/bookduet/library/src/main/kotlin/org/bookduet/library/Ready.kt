package org.bookduet.library

/**
 * Says that something the reader waited for is there, when they want to hear of it and aren't in the app. A book saved
 * on the phone says so by itself; whoever makes a voice calls this when the last chapter is made.
 */
interface Ready {
    /** Something was asked for that takes a while: the first time, the reader says whether the app may tell of it. */
    suspend fun awaited()

    suspend fun voice(work: Long)
}
