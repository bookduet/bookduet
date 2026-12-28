package org.bookduet.ratings

import kotlinx.coroutines.flow.Flow

/** Whether the reader has the app on the screen. Android also starts it for a sync or for the player alone. */
interface AppIsOpen {
    val now: Flow<Boolean>
}
