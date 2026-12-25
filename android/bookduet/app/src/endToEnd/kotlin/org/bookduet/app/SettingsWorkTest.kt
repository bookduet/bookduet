// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.reading
import org.bookduet.app.world.work
import org.bookduet.library.Goals
import org.bookduet.store.Setting
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** What the drawings of the settings can't show: that a choice does what it says, in the whole app. */
@RunWith(AndroidJUnit4::class)
class SettingsWorkTest : Checks() {
    private fun on(code: String, vararg parts: World.Part, check: Walker.() -> Unit) {
        inApp(code, *parts) { it.check() }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    private fun Walker.settings(): List<Setting> = runBlocking { world.database.settings().all().first() }

    /** The colour of the page where nothing is drawn: in the lowest corner. */
    private fun Walker.page(): Int = app.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        .let { it.getPixel(it.width - 1, it.height - 1) }

    @Test
    fun `the whole app follows a new look at once`() = on("H2") {
        val dark = page()
        tap("H2", "Light")
        assertThat(soon { page() == White }).isTrue()
        tap("H2", "Dark")
        assertThat(soon { page() == dark }).isTrue()
        tap("H2", "True black")
        assertThat(soon { page() == Black }).isTrue()
    }

    @Test
    fun `an accent and the colours of the page are remembered`() = on("H2") {
        tap("H2", "Plum")
        assertThat(soon { isOn("H2", "Plum") == true && isOn("H2", "Pine") == false }).isTrue()
        tap("H2", "In light")
        tap("H13", "White")
        assertThat(soon { settings().contains(Setting("page.light", "White")) }).isTrue()
    }

    @Test
    fun `a notification that is turned on is remembered and its time can be chosen`() = on("H5") {
        tap("H5", "Reading reminder")
        assertThat(soon { isOn("H5", "Reading reminder") == true }).isTrue()
        assertThat(world.phone.asked).isEmpty()
        tap("H5", "What time")
        tap("H13", "Use this time")
        assertThat(soon { settings().contains(Setting(Goals.RemindAt.name, "${21 * 60}")) }).isTrue()
    }

    @Test
    fun `a copy joins what is on the phone once the reader is sure`() = on(
        "H8",
        World.Part { reading("Белая гвардия") { it.copy(fraction = 0.1, openedAt = null, startedAt = null) } }
    ) {
        fun fraction() =
            runBlocking { with(world) { database.readings().of(work("Белая гвардия")).first()!!.fraction } }
        tap("H8", "Restore from a file")
        expect("I17")
        assertThat(exists("with 1 book and 0 notes")).isTrue()
        assertThat(fraction()).isEqualTo(0.1)
        tap("I17", "Bring back")
        assertThat(soon { exists("All of it is back") }).isTrue()
        assertThat(fraction()).isEqualTo(0.5)
    }

    @Test
    fun `a file that is no copy is told of and changes nothing`() = on(
        "H8",
        World.Part { phone.file = phone.file!!.copy(address = "file:///nowhere.zip") }
    ) {
        tap("H8", "Restore from a file")
        assertThat(soon { exists("Nothing was changed") }).isTrue()
        assertThat(shown()).doesNotContain("I17")
    }

    @Test
    fun `a saved copy is one that can be read again`() = on("H8") {
        tap("H8", "Save to a file")
        assertThat(soon { exists("The copy is saved") }).isTrue()
        val (name, bytes) = world.phone.saved.single()
        assertThat(name).isEqualTo("BookDuet 2026-12-24.zip")
        assertThat(bytes.size).isGreaterThan(500)
        assertThat(soon { exists("Last copy: today") }).isTrue()
    }

    private companion object {
        const val White = -1
        const val Black = 0xFF shl 24
    }
}
