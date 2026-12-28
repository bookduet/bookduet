package org.bookduet.screen.discover

import kotlinx.coroutines.CoroutineScope
import org.bookduet.testing.suggesting.TestPhone

/** With what only Discover has. */
internal class DiscoverPhone : TestPhone() {
    val filter = KeptFilter(settings, ways)
    val lists = BestLists(server, shelf, free, hand)

    fun later(scope: CoroutineScope) = Later(settings, server, free, ways, clock, scope)
}
