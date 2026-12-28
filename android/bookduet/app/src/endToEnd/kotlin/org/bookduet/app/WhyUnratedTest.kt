@file:Suppress("FunctionNaming", "MagicNumber")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.bookduet.app.world.NoServerOfOurs
import org.bookduet.app.world.OtherReaders
import org.bookduet.app.world.RatingSites
import org.bookduet.app.world.UnratedAcademy
import org.bookduet.app.world.answer
import org.bookduet.app.world.sample
import org.bookduet.app.world.work
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.ratings.RatingChoices
import org.bookduet.store.Setting
import org.junit.Test
import org.junit.runner.RunWith

/** What the page of a book says when there is no rating, and where that leads. */
@RunWith(AndroidJUnit4::class)
class WhyUnratedTest : Checks() {

    private fun answersScores(response: MockResponse) = World.Part {
        network.add(0) { request -> response.takeIf { request.target.endsWith("/bookduet/scores") } }
    }

    /** Nobody was asked about it yet. */
    private val neverAsked = World.Part { database.books().forgetWhenScored() }

    private fun Walker.openAcademy() = open(To.Book(BookRef.Yours(runBlocking { world.work("The Academy") })))

    @Test
    fun `asking again brings a rating that came in the meantime`() = walk("D13") {
        val rated = """{"scores":[{"key":"a","score":4.1,"ratings":90}],"settled":[0]}"""
        world.answer("POST /api/v1/bookduet/score", sample("score"))
        // The last one that fits a question answers it.
        world.answer("POST /api/v1/bookduet/scores", rated)
        tap("D13", "Ask again")
        see("D3", "A typical book gets 4.0")
        tap("D3", "Back")
        see("D1", "90 ratings")
    }

    @Test
    fun `the reader can rate what nobody else has rated`() = walk("D13") {
        tap("D13", "4 stars")
        assertThat(soon { reading("The Academy")?.stars == 4 }).isTrue()
    }

    @Test
    fun `a phone alone says what it asked and what only a server can`() =
        walk("B1", UnratedAcademy, NoServerOfOurs, RatingSites, neverAsked) {
            openAcademy()
            assertThat(later { exists("No ratings yet") }).isTrue()
            tap("D12", "No ratings yet")
            see("D13", "This phone asked 2 sites today.", "Doesn't have it", "Only a server can ask them")
            tap("D13", "Goodreads, LiveLib, Amazon, Audible")
            expect("I19")
        }

    @Test
    fun `with ratings off it says so and leads to where they are turned on`() = walk("B1", UnratedAcademy) {
        runBlocking {
            world.database.settings().put(Setting(RatingChoices.Shown.name, RatingChoices.Show.No.name))
        }
        openAcademy()
        see("D1", "Ratings are off")
        tap("D1", "Turn on")
        expect("I8")
    }

    @Test
    fun `without a connection ratings come later and they do`() =
        walk("B5", UnratedAcademy, NoServerOfOurs, RatingSites, neverAsked) {
            openAcademy()
            see("D1", "Ratings come when you are online")
            assertThat(world.asksForRatings).isEmpty()
            world.offline = false
            world.phone.online.value = true
            assertThat(later { exists("No ratings yet") }).isTrue()
        }

    @Test
    fun `a server that wants a login leads to where one signs in`() =
        walk("B1", OtherReaders, UnratedAcademy, neverAsked, answersScores(MockResponse(code = 401))) {
            openAcademy()
            tap("D1", "Sign in to your server for ratings")
            assertThat(soon { shown().any { it in listOf("I3", "I5", "I14") } }).isTrue()
        }

    @Test
    fun `an old score says from when it is while the server is silent`() =
        walk("B1", OtherReaders, UnratedAcademy, answersScores(MockResponse(code = 500))) {
            val long = 12L * 24 * 60 * 60 * 1000
            runBlocking {
                val book = world.work("The Academy")
                world.database.books().setScore(book, 4.3, 48_000, at = world.clock.millis() - long)
            }
            openAcademy()
            see("D1", "48K, from")
        }
}
