package org.bookduet.screen.connect

import kotlinx.coroutines.flow.flowOf
import org.bookduet.ratings.Connection

internal object AlwaysOnline : Connection {
    override val online = flowOf(true)
}
