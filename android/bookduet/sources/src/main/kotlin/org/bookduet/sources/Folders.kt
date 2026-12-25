package org.bookduet.sources

import kotlinx.coroutines.flow.Flow

/** A source made of folders on this phone, which the reader picks. What changes shows after the next check. */
interface Folders {
    /** [there] is false while Android can't show it, such as one on a card that was taken out. */
    data class Folder(val address: String, val name: String, val there: Boolean = true)

    fun all(): Flow<List<Folder>>

    suspend fun add(address: String)

    suspend fun remove(address: String)
}
