// The tests are named by sentences: without commas and apostrophes, which a phone's code can't have in a name.
@file:Suppress("FunctionNaming")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.bookduet.app.world.DrawnServer
import org.bookduet.app.world.HomeServer
import org.junit.Test
import org.junit.runner.RunWith

/** A book that the server reads ahead, in the whole app. */
@RunWith(AndroidJUnit4::class)
class WholeBookTest : Checks() {
    @Test
    fun `a whole book is made at night until the reader stops it`() = walk("D18") {
        server().reader.run { progress = progress.copy(made = listOf(0.0, 0.0, 0.0)) }
        tap("D18", "Only at night")
        tap("D18", "Make it")
        assertThat(sees("D8", "Waits for the night")).isTrue()
        tap("D8", "Stop making the book")
        assertThat(sees("D8", "Make the whole book")).isTrue()
    }

    @Test
    fun `a server that is away makes nothing and the reader hears of it`() = walk("D18") {
        server().isAway = true
        tap("D18", "Make it")
        assertThat(soon { exists("Your server didn't answer. Check the connection and try again.") }).isTrue()
    }

    private fun Walker.server() = world.sources.getValue(HomeServer.Id) as DrawnServer
}
