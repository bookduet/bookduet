@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package org.bookduet.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.request.ImageRequest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.answer
import org.bookduet.app.world.type
import org.junit.Test
import org.junit.runner.RunWith

/** What the reader does with a server from one screen to the next. */
@RunWith(AndroidJUnit4::class)
class SourcesWalksTest : Checks() {

    @Test
    fun `a server that gives no answer is named and the form stays filled`() = walk("I3") {
        world.offline = true
        tap("I3", "Sign in")
        see("I6", "Can't reach this server", "home.example didn't answer on port 8444. Is Tailscale or your VPN on?")
        see("I6", "home.example:8444/books", "reader")
        world.offline = false
        tap("I6", "Sign in")
        expect("I10")
    }

    @Test
    fun `a wrong password is said and can be typed again`() = walk("I3") {
        world.answer("POST /books/api/v1/auth/login", """{"message":"Invalid credentials"}""", 401)
        tap("I3", "Sign in")
        see("I6", "Wrong username or password", "The server is fine. Tap the eye to check what you typed.", "reader")
        assertThat(connected()).hasSize(2)
    }

    @Test
    fun `a key with a foreign letter is a wrong key`() = walk("I5") {
        tap("I5", "API key")
        // The first letter is a Russian one.
        type("I5", "API key", "\u0441ecret")
        tap("I5", "Sign in")
        see("I6", "The server doesn't know this key", "Copy it again from the server's settings, all of it.")
    }

    @Test
    fun `a cover comes from its server with the login`() = walk("I1") {
        val seen = CopyOnWriteArrayList<String?>()
        world.network.add(0) { request ->
            if (request.target.endsWith("/cover")) seen += request.headers["Authorization"]
            null
        }
        val duet = ApplicationProvider.getApplicationContext<DuetApplication>()
        val cover = "https://home.example:8444/books/api/v1/books/1/cover"
        runBlocking { duet.newImageLoader(duet).execute(ImageRequest.Builder(duet).data(cover).build()) }
        assertThat(seen).containsExactly("Bearer access")
    }

    @Test
    fun `Calibre typed as BookOrbit is added with the address that was typed`() = walk("I6") {
        tap("I6", "Add it as Calibre")
        see("I4", "home.example:8444/books")
        tap("I4", "Connect")
        expect("I10")
        see("I10", "Connected", "home.example:8444/books")
    }

    @Test
    fun `a new server brings its books and is among the sources`() = walk("I13") {
        type("I13", "Name", "My catalogue")
        tap("I13", "Connect")
        see("I10", "My catalogue", "Connected")
        tap("I10", "Back")
        see("I1", "My catalogue", "Home server", "This phone")
    }

    @Test
    fun `a catalogue says when it goes to its address at home`() = walk("I13") {
        tap("I13", "Connection details")
        type("I15", "Address on my Wi-Fi", "http://192.168.1.20/cops")
        val note = "If your catalogue asks for a login, this address is only used with https://, " +
            "or when the catalogue's usual address has /opds in it."
        see("I15", note)
        type("I15", "Address on my Wi-Fi", "https://192.168.1.20/cops")
        assertThat(sees("I15", note)).isFalse()
    }

    @Test
    fun `an address without a server cannot be saved`() = walk("I13") {
        world.answer("GET /opds", "<html>A shop</html>")
        tap("I13", "Connect")
        expect("I6")
        assertThat(connected()).hasSize(2)
    }

    @Test
    fun `a changed login keeps the source and its books`() = walk("I10") {
        val books = books()
        tap("I10", "Change address or password")
        see("I3", "home.example:8444/books", "reader")
        type("I3", "Password", "new")
        tap("I3", "Sign in")
        expect("I10")
        assertThat(connected()).containsExactly("home", "phone")
        assertThat(books()).isEqualTo(books)
    }

    @Test
    fun `a removed server takes its books and a saved one stays`() = walk("I17") {
        tap("I17", "Remove")
        expect("I1")
        soon { connected() == listOf("phone") }
        assertThat(connected()).containsExactly("phone")
        assertThat(world.secrets.kept).doesNotContainKey(HomeServer.Id)
    }

    private fun Walker.connected() = runBlocking { world.database.connections().all().first().map { it.id } }

    private fun Walker.books() = runBlocking {
        world.database.connections().sizes().first().find { it.source == HomeServer.Id }?.books
    }

    private fun Walker.see(code: String, vararg labels: String) {
        expect(code)
        labels.forEach { assertWithMessage("$it on $code").that(sees(code, it)).isTrue() }
    }
}
