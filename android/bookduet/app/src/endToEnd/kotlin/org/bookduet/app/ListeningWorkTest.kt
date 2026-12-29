// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import android.Manifest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnSpeech
import org.bookduet.app.world.work
import org.bookduet.library.ListenChoices
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.nav.To
import org.bookduet.player.PhoneVoice
import org.bookduet.player.Speech
import org.bookduet.store.Saving
import org.bookduet.store.SavingState
import org.bookduet.store.Setting
import org.junit.Test
import org.junit.runner.RunWith

/** What the drawings of listening can't show, in the whole app. */
@RunWith(AndroidJUnit4::class)
class ListeningWorkTest : Checks() {
    private val listening get() = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening

    private fun Walker.book(title: String) = runBlocking { world.work(title) }

    private fun onMain(what: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(what)

    private fun set(name: String, value: Any) = World.Part { database.settings().put(Setting(name, "$value")) }

    @Test
    fun `a book heard to its end can be opened in the player again`() = walk("E7") {
        onMain { listening.seek(listening.now.value!!.ofMillis!! - 300) }
        expect("D5")
        assertThat(listening.now.value!!.finished).isTrue()
        open(To.Player(book("Жизнь Пи")))
        expect("E7")
        assertThat(soon { "D5" in shown() }).isFalse()
        open(To.Player(book("Жизнь Пи"), atMillis = 0))
        assertThat(soon { sees("E7", "[pause]") }).isTrue()
        assertThat(shown()).doesNotContain("D5")
    }

    @Test
    fun `who prefers the voice of the phone sees that it reads a book`() =
        walk("D4", set(ListenChoices.Aloud.name, Reader.Phone)) {
            open(To.Narrators(book("Черный маг")))
            assertThat(soon { isOn("D15", "This phone's voice") == true }).isTrue()
            assertThat(isOn("D15", "AI voice")).isFalse()
        }

    @Test
    fun `an online voice is offered only once the reader lets it have the text`() = walk(
        "H11",
        World.Part { speech = WithOnlineVoice }
    ) {
        assertThat(sees("H11", "Online, off in Privacy")).isTrue()
        tap("H11", "Phone voice 2")
        assertThat(soon { exists("Online voices get the text they read") }).isTrue()
        assertThat(isOn("H11", "Phone voice 2")).isFalse()
        app.onNode(hasText("Privacy") and hasClickAction()).performClick()
        expect("H7")
        tap("H7", "AI outside my server")
        tap("H7", "Back")
        assertThat(sees("H11", "Online, gets the text it reads")).isTrue()
        tap("H11", "Phone voice 2")
        assertThat(soon { isOn("H11", "Phone voice 2") == true }).isTrue()
        open(To.Narrators(book("Черный маг")))
        assertThat(sees("D15", "Online, gets the text it reads")).isTrue()
    }

    private object WithOnlineVoice : Speech by DrawnSpeech {
        override suspend fun voices() = DrawnSpeech.voices() +
            PhoneVoice("ru-net", Locale.forLanguageTag("ru-RU"), offline = false, quality = 500)
    }

    @Test
    fun `the first voice that is made asks once whether the app may tell of it`() = walk("D8") {
        assertThat(soon { world.phone.permissions.isNotEmpty() }).isTrue()
        tap("D8", "Save the whole book")
        assertThat(world.phone.permissions).containsExactly(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun `the first book that is saved asks once whether the app may tell of it`() = walk("D1") {
        assertThat(world.phone.permissions).isEmpty()
        ask("Ампир «В»")
        assertThat(soon { world.phone.permissions.isNotEmpty() }).isTrue()
        runBlocking { world.database.savings().all().first().forEach { world.database.savings().delete(it.copy) } }
        app.waitForIdle()
        ask("Черный маг")
        assertThat(soon { world.phone.permissions.size > 1 }).isFalse()
        assertThat(world.phone.permissions).containsExactly(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun `who wants no word of it or has refused before is never asked`() {
        walk("D1", set("notify.ready", false)) {
            ask("Ампир «В»")
            assertThat(soon { world.phone.permissions.isNotEmpty() }).isFalse()
        }
        walk("D1", World.Part { phone.refused = true }) {
            ask("Ампир «В»")
            assertThat(soon { world.phone.permissions.isNotEmpty() }).isFalse()
        }
    }

    /** A book is asked for, as on any of the screens that can. */
    private fun Walker.ask(title: String) = runBlocking {
        val copy = world.database.books().copies(world.work(title)).first()
        world.database.savings().put(Saving(copy.id, SavingState.Waiting, askedAt = 1))
    }
}
