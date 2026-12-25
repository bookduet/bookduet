package org.bookduet.library

/**
 * Says that something the reader waited for is there, when they want to hear of it and aren't in the app. A book saved
 * on the phone says so by itself; whoever makes a voice calls this when the last chapter is made.
 */
interface Ready {
    suspend fun voice(work: Long)
}
