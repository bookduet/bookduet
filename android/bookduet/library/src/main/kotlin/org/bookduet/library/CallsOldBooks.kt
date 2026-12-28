package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.bookduet.store.Nexts

/**
 * Works out what the books are called that an older version of the app stored. The update of the tables doesn't, as a
 * large library would keep the reader waiting. Until it is done, only books written the very same are known again.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class CallsOldBooks(private val nexts: Nexts, private val scope: CoroutineScope) : AtStart {
    override fun start() {
        scope.launch(Dispatchers.Default) {
            while (nexts.fillCalled(AtOnce)) Unit
        }
    }

    private companion object {
        /** Each time, everything on the screen that shows books looks at them again. */
        const val AtOnce = 5_000
    }
}
