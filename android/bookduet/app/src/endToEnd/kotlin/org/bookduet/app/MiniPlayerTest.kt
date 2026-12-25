package org.bookduet.app

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnPlace
import org.bookduet.app.world.work
import org.bookduet.nav.To
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The part of B13 that is on every tab. The rest of that drawing is Home. */
@RunWith(AndroidJUnit4::class)
class MiniPlayerTest {

    @get:Rule
    val app = createEmptyComposeRule()

    @After
    fun close() = World.now.close()

    @Test
    fun whatPlaysIsOnEveryTabAndNowhereElse() {
        World.now = World().with(listOf(DrawnLibrary, DrawnPlace))
        ActivityScenario.launch(MainActivity::class.java).use {
            val walker = Walker(app, World.now)
            assertFalse(walker.exists("[mini player]"))
            walker.open(To.Player(runBlocking { World.now.work("Жизнь Пи") }))
            walker.expect("E7")
            assertTrue(walker.sees("E7", "Глава 31"))
            assertFalse(walker.exists("[mini player]"))
            walker.tap("E7", "Back")
            listOf("Library", "Discover", "More", "Home").forEach { tab ->
                walker.tab(tab)
                assertTrue(tab, walker.soon { walker.exists("Глава 31, 19 min left") })
                assertTrue(tab, walker.exists("[mini player]"))
            }
            walker.tap("B13", "[pause]")
            assertTrue(walker.soon { walker.exists("[play]") })
        }
    }
}
