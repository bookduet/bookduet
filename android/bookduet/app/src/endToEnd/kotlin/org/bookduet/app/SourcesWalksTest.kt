@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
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
    fun `a server that doesn't answer is named, and the form stays filled`() = walk("I3") {
        world.offline = true
        tap("I3", "Sign in")
        see("I6", "Can't reach this server", "home.example didn't answer on port 8444. Is Tailscale or your VPN on?")
        see("I6", "home.example:8444/books", "reader")
        world.offline = false
        tap("I6", "Sign in")
        expect("I10")
    }

    @Test
    fun `a wrong password is said, and can be typed again`() = walk("I3") {
        world.answer("POST /books/api/v1/auth/login", """{"message":"Invalid credentials"}""", 401)
        tap("I3", "Sign in")
        see("I6", "Wrong username or password", "The server is fine. Tap the eye to check what you typed.", "reader")
        assertThat(connected()).hasSize(2)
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
    fun `an address without a server can't be saved`() = walk("I13") {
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
    fun `a removed server takes its books, and a saved one stays`() = walk("I17") {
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
