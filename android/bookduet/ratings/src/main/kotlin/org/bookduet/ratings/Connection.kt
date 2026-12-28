package org.bookduet.ratings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** Whether the phone has a network. */
interface Connection {
    val online: Flow<Boolean>
}

/** Comes when there is a network again. */
internal val Connection.back: Flow<Unit> get() = online.distinctUntilChanged().drop(1).filter { it }.map {}
