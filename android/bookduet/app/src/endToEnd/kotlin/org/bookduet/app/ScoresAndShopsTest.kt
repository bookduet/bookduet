@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.SourcesArea.told
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.answer
import org.bookduet.app.world.type
import org.junit.Test
import org.junit.runner.RunWith

/** What the reader does with ratings, shops and free libraries. */
@RunWith(AndroidJUnit4::class)
class ScoresAndShopsTest : Checks() {

    @Test
    fun `an official source is turned off and on without a question`() = walk("I8") {
        tap("I8", "FantLab")
        assertThat(soon { isOn("I8", "FantLab") == false && told("fantlab", """"on":false""") }).isTrue()
        tap("I8", "FantLab")
        assertThat(soon { told("fantlab", """"on":true""") }).isTrue()
        tap("I8", "Back")
        see("I1", "3 sources on")
    }

    @Test
    fun `one that is on is turned off without a question, and counted`() = walk("I9") {
        tap("I9", "Turn on")
        assertThat(soon { isOn("I8", "Goodreads") == true }).isTrue()
        tap("I8", "Goodreads")
        assertThat(soon { isOn("I8", "Goodreads") == false && shown() == setOf("I8") }).isTrue()
        tap("I8", "Open Library")
        tap("I8", "Back")
        see("I1", "2 sources on")
    }

    @Test
    fun `a switch goes back when the server doesn't take it`() = walk("I8") {
        world.answer("PUT /books/api/v1/bookduet/sources", "", 500)
        tap("I8", "FantLab")
        assertThat(soon { exists("Your server didn't take it, so nothing changed.") }).isTrue()
        assertThat(soon { isOn("I8", "FantLab") == true }).isTrue()
    }

    /** Our server with one more site for ratings, that needs a key of the reader's own or not. */
    private fun knows(name: String, needsLogin: Boolean, signedIn: Boolean) = World.Part {
        val site = """{"id":"more","name":"$name","kind":"Ratings","on":true,"needsLogin":$needsLogin},"""
        val sample = World::class.java.getResource("/sources.json")!!.readText()
        answer(
            "GET /books/api/v1/bookduet/sources",
            sample.replaceFirst("[", "[$site").replace(""""signedIn": true""", """"signedIn": $signedIn""")
        )
    }

    @Test
    fun `a site that needs a key asks for it before it is on`() =
        walk("I8", knows("Times", needsLogin = true, signedIn = true)) {
            assertThat(isOn("I8", "Times")).isFalse()
            tap("I8", "Times")
            see("I9", "Turn on Times?")
            type("I9", "API key", "my key")
            tap("I9", "Turn on")
            assertThat(soon { isOn("I8", "Times") == true && told("more", """"token":"my key"""") }).isTrue()
        }

    @Test
    fun `Hardcover asks one to sign in on its own page`() =
        walk("I8", knows("Times", needsLogin = false, signedIn = false)) {
            see("I8", "Needs you to sign in")
            tap("I8", "Hardcover")
            expect("I7")
        }

    @Test
    fun `without our server Hardcover still brings shelves, and says what its scores need`() = walk("I7") {
        runBlocking { world.database.connections().delete(HomeServer.Id) }
        see("I7", "Your own server does this. Add it first.")
        tap("I7", "Sign in with the browser")
        expect("G3")
        assertThat(world.serverTold).isEmpty()
    }

    @Test
    fun `without our server the free libraries are there, and the rest says what it needs`() = walk("I11") {
        runBlocking { world.database.connections().delete(HomeServer.Id) }
        see("I11", "Your server knows the shops", "Add a source")
        assertThat(isOn("I11", "LibriVox")).isTrue()
        tap("I11", "LibriVox")
        assertThat(soon { isOn("I11", "LibriVox") == false }).isTrue()
        tap("I11", "Add a source")
        expect("I2")
    }

    @Test
    fun `a free library that is off is no longer counted`() = walk("I11") {
        tap("I11", "LibriVox")
        assertThat(soon { isOn("I11", "LibriVox") == false }).isTrue()
        tap("I11", "Back")
        see("I1", "7 on, United Kingdom")
    }

    @Test
    fun `one site can be that of another country`() = walk("I12") {
        tap("I12", "Audible")
        tap("H13", "Germany")
        see("I12", "audible.de", "amazon.co.uk")
        assertThat(soon { isOn("I12", "Same as my country") == false }).isTrue()
        assertThat(soon { told("audible", """"country":"DE"""") }).isTrue()
        assertThat(told("amazon", "country")).isFalse()
        tap("I12", "Same as my country")
        see("I12", "audible.co.uk")
        assertThat(soon { world.serverTold.last() == "audible" to """{"country":""}""" }).isTrue()
    }

    @Test
    fun `a shop that is turned off is off on the server too`() = walk("I12") {
        tap("I12", "Show in search and Discover")
        assertThat(soon { told("amazon-shop", """"on":false""") }).isTrue()
        tap("I12", "Back")
        tap("I11", "Back")
        see("I1", "7 on, United Kingdom")
    }

    @Test
    fun `Hardcover signs in, and the server and the history get what the reader chose`() = walk("I7") {
        tap("I7", "Sign in with the browser")
        expect("G3")
        assertThat(world.phone.opened).containsExactly("https://hardcover.app/link?user_code=KXPD-42")
        assertThat(world.secrets.kept.getValue("hardcover")).containsAtLeast("token", "hc_at_1", "renew", "hc_rt_1")
        assertThat(soon { told("hardcover", """"token":"hc_at_1"""") }).isTrue()
        tap("G3", "Back")
        see("I7", "Signed in")
        tap("I7", "Sign out")
        assertThat(soon { !world.secrets.kept.containsKey("hardcover") }).isTrue()
        assertThat(soon { told("hardcover", """"token":""""") }).isTrue()
        see("I7", "KXPD-42")
    }

    @Test
    fun `without its shelves one stays, and is signed in`() = walk("I7") {
        tap("I7", "Bring my shelves")
        tap("I7", "Sign in with the browser")
        see("I7", "Signed in")
        assertThat(runBlocking { world.database.pastBooks().imports().first() }).isEmpty()
    }

    private fun Walker.see(code: String, vararg texts: String) {
        expect(code)
        texts.forEach { assertWithMessage("$it on $code").that(sees(code, it)).isTrue() }
    }
}
