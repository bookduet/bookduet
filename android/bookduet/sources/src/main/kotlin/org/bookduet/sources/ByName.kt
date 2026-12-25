package org.bookduet.sources

import org.bookduet.store.Work

/**
 * Our own server, which knows a book by its name. The same book from a folder on one phone and from a server on another
 * is one there.
 */
interface ByName {
    /** Null without such a server. It isn't asked anything yet. */
    suspend fun find(work: Work): Found?

    /** [source] is the one the server was connected as, and [key] the name it knows the book by. */
    class Found(val source: String, val key: String, val sync: Sync)
}
