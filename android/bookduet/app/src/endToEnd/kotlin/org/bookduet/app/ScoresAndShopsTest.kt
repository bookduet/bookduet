@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.SourcesArea.told
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.NotAskedYet
import org.bookduet.app.world.answer
import org.bookduet.app.world.scores
import org.bookduet.app.world.type
import org.bookduet.nav.To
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
    fun `one that is on is turned off without a question and counted`() = walk("I9") {
        tap("I9", "Turn on")
        assertThat(soon { isOn("I8", "Goodreads") == true }).isTrue()
        tap("I8", "Goodreads")
        assertThat(soon { isOn("I8", "Goodreads") == false && shown() == setOf("I8") }).isTrue()
        tap("I8", "Open Library")
        tap("I8", "Back")
        see("I1", "2 sources on")
    }

    @Test
    fun `a site can be asked about the books in lists too`() = walk("I9") {
        assertThat(isOn("I9", "Books I open")).isTrue()
        tap("I9", "Books in my lists too")
        assertThat(soon { isOn("I9", "Books I open") == false }).isTrue()
        tap("I9", "Turn on")
        assertThat(soon { told("goodreads", """"on":true,"lists":true""") }).isTrue()
        see("I8", "Books in my lists too")
    }

    @Test
    fun `the server stops looking up all its books and goes on`() = walk("I8") {
        see("I8", "40,000 of 155,212, about 6 days left")
        tap("I8", "Rate every book")
        assertThat(soon { told("library", """"on":false""") && !exists("about 6 days left") }).isTrue()
        tap("I8", "Rate every book")
        see("I8", "about 6 days left")
        assertThat(world.serverTold.last()).isEqualTo("library" to """{"on":true}""")
    }

    @Test
    fun `somebody else than the owner sees nothing about the library of the server`() = walk("I8") {
        world.answer("GET /books/api/v1/bookduet/library", "", 403)
        open(To.Sources)
        open(To.RatingSources)
        see("I8", "Goodreads")
        assertThat(soon { exists("Rate every book") }).isFalse()
    }

    @Test
    fun `a switch goes back when the server refuses it`() = walk("I8") {
        world.answer("PUT /books/api/v1/bookduet/sources", "", 500)
        tap("I8", "FantLab")
        assertThat(soon { exists("Your server didn't take it, so nothing changed.") }).isTrue()
        assertThat(soon { isOn("I8", "FantLab") == true }).isTrue()
    }

    /** Our server with one more site for ratings, that needs a key of the reader's own or not. */
    private fun knows(name: String, needsLogin: Boolean, signedIn: Boolean) = World.Part {
        val site = """{"id":"more","name":"$name","kind":"Ratings","on":true,"needsLogin":$needsLogin},"""
        val sample = World::class.java.getResource("/sources.json")!!.readText()
        scores(sample.replaceFirst("[", "[$site").replace(""""signedIn": true""", """"signedIn": $signedIn"""))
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
            see("I8", "Free account needed")
            tap("I8", "Hardcover")
            expect("I7")
        }

    @Test
    fun `without our server Hardcover brings shelves and the phone uses its scores`() = walk("I18") {
        tap("I18", "Hardcover")
        see("I7", "Use its scores")
        tap("I7", "Sign in with the browser")
        expect("G3")
        open(To.RatingSources)
        assertThat(soon { isOn("I18", "Hardcover") == true }).isTrue()
        open(To.Hardcover)
        tap("I7", "Use its scores")
        open(To.RatingSources)
        assertThat(soon { isOn("I18", "Hardcover") == false }).isTrue()
        assertThat(world.serverTold).isEmpty()
    }

    @Test
    fun `who wants no ratings sees none and nobody is asked`() = walk("I18") {
        tap("I18", "Show ratings")
        assertThat(soon { isOn("I18", "Show ratings") == false && !exists("Open Library") }).isTrue()
        world.asksForRatings.clear()
        open(To.Library())
        assertThat(sees("B2", "Черный маг")).isTrue()
        assertThat(soon { !exists("4.3") }).isTrue()
        assertThat(soon { world.asksForRatings.isNotEmpty() }).isFalse()
        open(To.Sources)
        see("I1", "Off")
    }

    @Test
    fun `a site that is off is no longer asked`() = walk("I18", NotAskedYet) {
        tap("I18", "Show ratings")
        tap("I18", "FantLab")
        assertThat(soon { isOn("I18", "FantLab") == false }).isTrue()
        world.asksForRatings.clear()
        open(To.Library())
        assertThat(later { score("Жизнь Пи") != null }).isTrue()
        assertThat(world.asksForRatings.filter { it.startsWith("/search-works") }).isEmpty()
        open(To.Sources)
        see("I1", "1 source on")
    }

    @Test
    fun `without our server the free libraries are there and the rest says what it needs`() = walk("I11") {
        runBlocking { world.database.connections().delete(HomeServer.Id) }
        see("I11", "need a server of your own", "What a server adds")
        assertThat(isOn("I11", "LibriVox")).isTrue()
        tap("I11", "LibriVox")
        assertThat(soon { isOn("I11", "LibriVox") == false }).isTrue()
        tap("I11", "What a server adds")
        expect("I19")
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
    fun `Hardcover signs in and the server and the history get what the reader chose`() = walk("I7") {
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
    fun `without its shelves one stays and is signed in`() = walk("I7") {
        tap("I7", "Bring my shelves")
        tap("I7", "Sign in with the browser")
        see("I7", "Signed in")
        assertThat(runBlocking { world.database.pastBooks().imports().first() }).isEmpty()
    }
}
