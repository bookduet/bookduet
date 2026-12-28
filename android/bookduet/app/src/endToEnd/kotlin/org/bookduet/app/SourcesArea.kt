package org.bookduet.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.AnotherServer
import org.bookduet.app.world.AudiobookshelfAnswers
import org.bookduet.app.world.CalibreAnswers
import org.bookduet.app.world.CatalogueAnswers
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.HardcoverSite
import org.bookduet.app.world.HiddenLibrary
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.HomeServerAnswers
import org.bookduet.app.world.HomeServerBrowser
import org.bookduet.app.world.HomeServerConnected
import org.bookduet.app.world.KomgaAnswers
import org.bookduet.app.world.NoServerOfOurs
import org.bookduet.app.world.RatingSites
import org.bookduet.app.world.browserComesBack
import org.bookduet.app.world.type
import org.bookduet.nav.To

object SourcesArea : Area('I') {

    private const val Address = "Server address"

    init {
        at("I1", DrawnLibrary, HomeServerAnswers, HomeServerConnected) {
            tab("More")
            tap("F1", "Sources")
        }
        from("I1", "I2", "Add a source")
        forms()
        details()
        source()
        scoresAndShops()
    }

    private fun forms() {
        walkFrom("I2", "I3", HomeServerBrowser, browserComesBack("bookorbit://oauth2-callback")) {
            tap("I2", "BookDuet")
            type("I3", Address, "home.example:8444/books")
            type("I3", "Username or email", "reader")
            type("I3", "Password", "secret")
        }
        walkFrom("I2", "I4", CalibreAnswers) {
            tap("I2", "Calibre")
            type("I4", Address, "http://192.168.1.20:8080")
        }
        walkFrom("I2", "I5", AudiobookshelfAnswers, browserComesBack("bookduet://oauth")) {
            tap("I2", "Audiobookshelf")
            type("I5", Address, "home.example/audio")
        }
        tapping("I5", "API key", "ask for a key") { soon { isOn("I5", "API key") == true && !sees("I5", "Username") } }
        walkFrom("I2", "I14", KomgaAnswers) {
            tap("I2", "Komga or Kavita")
            type("I14", Address, "home.example:25600")
        }
        tapping("I14", "Kavita", "change the server") { soon { isOn("I14", "Kavita") == true } }
        tapping("I14", "Use an API key", "ask for a key") { soon { sees("I14", "Use a password") } }
        walkFrom("I2", "I13", CatalogueAnswers) {
            tap("I2", "Another catalogue")
            type("I13", "Catalogue address", "https://home.example/opds")
        }
        walkFrom("I2", "I6", AnotherServer) {
            tap("I2", "BookDuet")
            type("I3", Address, "home.example:8444/books")
            tap("I3", "Sign in")
        }
        val alone = "one problem at a time: SourcesWalksTest looks at the others"
        differs("I6", "Can't reach this server", null, alone)
        differs("I6", "home.example didn't answer on port 8444. Is Tailscale or your VPN on?", null, alone)
        differs("I6", "Wrong username or password", null, alone)
        differs("I6", "The server is fine. Tap the eye to check what you typed.", null, alone)
        val said = "it says how the drawing is meant"
        differs("I6", "One of these at a time, above the form. What you typed stays.", null, said)
    }

    private fun details() {
        walkFrom("I3", "I15") {
            tap("I3", "Connection details")
            tap("I15", "Add a header")
            type("I15 header", "Name", "X-Access-Id")
            type("I15 header", "Value", "secret")
            tap("I15 header", "Save")
        }
        tapping("I15", "X-Access-Id", "open the header") { soon { exists("Take away") } }
        tapping("I15", "Add a header", "ask for its name") { soon { exists("Value") } }
        tapping("I15", "Done", "go back to the form") { shows(listOf("I3")) }
    }

    private fun source() {
        from("I1", "I10", "Home server")
        tapping("I10", "Updated 2 min ago", "ask the server") { sees("I10", "Updated just now") }
        tapping("I10", "Check now", "ask the server") { sees("I10", "Updated just now") }
        from("I10", "I16", "Libraries", parts = listOf(HiddenLibrary))
        tapping("I16", "Done", "go back to the source") { shows(listOf("I10")) }
        from("I10", "I17", "Remove this source")
        tapping("I17", "Remove", "remove it") { shows(listOf("I1")) && soon { HomeServer.Id !in connected() } }
        tapping("I17", "Keep it", "keep it") { soon { shown() == setOf("I10") } && HomeServer.Id in connected() }
    }

    private fun scoresAndShops() {
        arriving("I7", To.Hardcover, DrawnLibrary, HomeServerAnswers, HomeServerConnected, HardcoverSite)
        from("I1", "I8", "3 sources on")
        differs("I8", "Litres", null, "Litres lets apps in only once they are published")
        from("I8", "I9", "Goodreads")
        tapping("I8", "Rate every book", "stop looking them up") {
            isOn("I8", "Rate every book") == false && told("library", """"on":false""")
        }
        tapping("I9", "Turn on", "have it on") {
            isOn("I8", "Goodreads") == true && told("goodreads", """"on":true,"lists":false""")
        }
        tapping("I9", "Books in my lists too", "choose it") { isOn("I9", "Books in my lists too") == true }
        tapping("I9", "Books I open", "keep it") { isOn("I9", "Books I open") == true }
        tapping("I9", "Leave off", "leave it off") { isOn("I8", "Goodreads") == false && !told("goodreads", "on") }
        tapping("I8", "Sign in", "open its page") { shows(listOf("I7")) }
        arriving("I18", To.RatingSources, DrawnLibrary, NoServerOfOurs, RatingSites, HardcoverSite)
        from("I18", "I19", "What a server adds")
        from("I1", "I11", "Shops and free books")
        from("I11", "I12", "Amazon and Audible")
    }

    /** Whether our server was told [what] about [source]. */
    internal fun Walker.told(source: String, what: String) =
        world.serverTold.any { (about, said) -> about == source && what in said }

    private fun Walker.connected() = runBlocking { world.database.connections().all().first().map { it.id } }
}
