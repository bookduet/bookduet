package org.bookduet.app

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

/**
 * What still waits for the main thread when a test ends would be dropped on this machine. Compose counts on it to run,
 * and would show no list in the tests after it. It has to be the outermost rule.
 */
class NothingWaits : ExternalResource() {
    override fun after() = InstrumentationRegistry.getInstrumentation().waitForIdleSync()
}
