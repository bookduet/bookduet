package org.bookduet.library

import kotlinx.coroutines.flow.Flow

/** What Home is made of, by the names of its parts, from the top. */
fun interface ArrangedHome {
    fun parts(): Flow<List<String>>
}
