package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.store.Other
import org.bookduet.store.Reading
import org.bookduet.store.Shared
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedOpinionsTest : WithWebsite() {

    init {
        website.keys += listOf("War" to "w1", "Peace" to "w2", "Hadji" to "w3", "Elsewhere" to "w4")
    }

    private suspend fun rate(title: String, stars: Int?, isOut: Boolean = false) = phone.database.readings()
        .put((reading(title) ?: Reading(phone.id(title))).copy(stars = stars, notMyTaste = isOut))

    private suspend fun here(title: String) = reading(title)?.let { it.stars to it.notMyTaste }

    private fun there(key: String) = website.opinions[key]?.let { it.stars to it.isOut }

    @Test
    fun `the stars of either side are on both, and the phone's count where they differ`() = runBlocking<Unit> {
        own("War", "Peace", "Hadji")
        rate("War", 5)
        rate("Hadji", null, isOut = true)
        website.think("w1", 2.0)
        website.think("w2", 4.5)
        settle()
        assertThat(here("War") to there("w1")).isEqualTo((5 to false) to (5.0 to false))
        // The half star that the phone can't show stays where it is.
        assertThat(here("Peace") to there("w2")).isEqualTo((5 to false) to (4.5 to false))
        assertThat(there("w3")).isEqualTo(null to true)
    }

    @Test
    fun `later changes go to the other side, also when they are taken back`() = runBlocking<Unit> {
        own("War", "Peace", "Hadji")
        rate("War", 5)
        rate("Peace", 4)
        rate("Hadji", null, isOut = true)
        settle()
        website.opinions -= "w1"
        website.think("w2", 1.0, isOut = true)
        website.opinions -= "w3"
        val _ = share()
        assertThat(listOf("War", "Peace", "Hadji").map { here(it) })
            .containsExactly(null to false, 1 to true, null to false).inOrder()
        settle()

        rate("War", 3)
        rate("Peace", null)
        assertThat(share()).contains("rate")
        assertThat(there("w1") to there("w2")).isEqualTo((3.0 to false) to null)
        settle()
    }

    @Test
    fun `half a star stays when only what is for the reader changes`() = runBlocking<Unit> {
        own("Peace")
        website.think("w2", 4.5)
        settle()
        rate("Peace", 5, isOut = true)
        settle()
        assertThat(there("w2")).isEqualTo(4.5 to true)
    }

    @Test
    fun `a book that the phone doesn't have gets its stars when it comes`() = runBlocking<Unit> {
        website.think("w1", 4.0)
        val _ = share()
        assertThat(share()).isEmpty()
        own("War")
        settle()
        assertThat(here("War")).isEqualTo(4 to false)
        assertThat(there("w1")).isEqualTo(4.0 to false)
    }

    @Test
    fun `a book that is gone from the phone keeps its stars on the website`() = runBlocking<Unit> {
        own("War", "Peace")
        rate("War", 5)
        settle()
        phone.database.readings().delete(listOf(phone.id("War")))
        phone.database.books().dropUntouched("s", listOf("War"))
        rate("Peace", 2)
        settle()
        assertThat(there("w1") to there("w2")).isEqualTo((5.0 to false) to (2.0 to false))
    }

    @Test
    fun `stars that are locked there come back to the phone`() = runBlocking<Unit> {
        own("War", "Peace")
        website.think("w1", 4.0)
        website.locked += listOf("w1", "w2")
        settle()
        rate("War", 1)
        rate("Peace", 1)
        settle()
        assertThat(here("War")).isEqualTo(4 to false)
        // There is nothing to put in the place of what the reader said here.
        assertThat(here("Peace")).isEqualTo(1 to false)
    }

    private suspend fun told(title: String, stars: Double) = bring(book(title, Website.Author).copy(stars = stars))

    @Test
    fun `what an old history told doesn't count against what the reader said on the website`() = runBlocking<Unit> {
        own("War", "Peace")
        told("War", 5.0)
        website.think("w1", 3.0)
        settle()
        assertThat(here("War") to there("w1")).isEqualTo((3 to false) to (3.0 to false))
        // Nor is it told as if the reader had said it here.
        told("Peace", 5.0)
        settle()
        assertThat(here("Peace") to there("w2")).isEqualTo((5 to false) to null)
        rate("Peace", 2)
        settle()
        assertThat(there("w2")).isEqualTo(2.0 to false)
    }

    @Test
    fun `a newer file of a history changes nothing that the reader said on the website`() = runBlocking<Unit> {
        own("War")
        told("War", 5.0)
        website.think("w1", 5.0)
        settle()
        told("War", 4.0)
        assertThat(here("War")).isEqualTo(4 to false)
        settle()
        assertThat(here("War") to there("w1")).isEqualTo((5 to false) to (5.0 to false))
    }

    @Test
    fun `stars that a copy brings back on a phone that shares already aren't news`() = runBlocking<Unit> {
        own("War", "Peace")
        rate("War", 5)
        rate("Peace", 5)
        settle()
        val old = phone.database.copying().shared()
        website.think("w1", 3.0)
        settle()
        old.forEach { phone.database.shared().put(it.copy(what = Shared.copied(it.what))) }
        rate("War", 5)
        website.think("w2", 2.0)
        settle()
        assertThat(here("War") to there("w1")).isEqualTo((3 to false) to (3.0 to false))
        assertThat(here("Peace") to there("w2")).isEqualTo((2 to false) to (2.0 to false))
        // From then on it is as before.
        rate("War", 5)
        settle()
        assertThat(there("w1")).isEqualTo(5.0 to false)
    }

    @Test
    fun `stars that go with a history stay on the website, and those that the reader clears don't`() =
        runBlocking<Unit> {
            own("War", "Peace")
            val import = told("War", 5.0)
            website.think("w1", 5.0)
            settle()
            phone.histories.remove(import)
            settle()
            assertThat(here("War") to there("w1")).isEqualTo((5 to false) to (5.0 to false))

            told("Peace", 4.0)
            website.think("w2", 4.0)
            settle()
            rate("Peace", null)
            settle()
            assertThat(here("Peace") to there("w2")).isEqualTo((null to false) to null)
        }

    @Test
    fun `what the reader undoes is undone there too, also when the book has another name there`() = runBlocking<Unit> {
        own("War")
        website.keys["Guerre"] = "w1"
        website.keys -= "War"
        website.keys["War"] = "w1"
        rate("War", null, isOut = true)
        settle()
        assertThat(there("w1")).isEqualTo(null to true)
        website.opinions["w1"] = website.opinions.getValue("w1").copy(title = "Guerre")
        phone.database.readings().delete(listOf(phone.id("War")))
        settle()
        assertThat(there("w1")).isNull()
        assertThat(phone.said.refused.first()).isEmpty()
    }

    @Test
    fun `two books there of one name keep their own stars`() = runBlocking<Unit> {
        own("War")
        rate("War", 5)
        website.keys["War (another)"] = "w9"
        website.think("w9", 3.0)
        website.opinions["w9"] = website.opinions.getValue("w9").copy(title = "War")
        settle()
        assertThat(here("War")).isEqualTo(5 to false)
        assertThat(there("w1") to there("w9")).isEqualTo((5.0 to false) to (3.0 to false))
    }

    @Test
    fun `a phone from an old copy takes what was said on the website since`() = runBlocking<Unit> {
        own("War", "Peace", "Hadji")
        rate("War", 5)
        rate("Peace", 4)
        val _ = phone.said.refuse(Other(key = "w4", title = "Elsewhere", author = Website.Author))
        settle()
        fromCopy()
        website.think("w1", 3.0)
        website.opinions -= "w2"
        website.think("w3", isOut = true)
        settle()
        assertThat(listOf("War", "Peace", "Hadji").map { here(it) })
            .containsExactly(3 to false, null to false, null to true).inOrder()
        assertThat(listOf("w1", "w2", "w4").map { there(it) })
            .containsExactly(3.0 to false, null, null to true).inOrder()
    }

    @Test
    fun `books that the reader doesn't have are refused and brought back on both sides`() = runBlocking<Unit> {
        website.think("w4", isOut = true)
        settle()
        assertThat(phone.said.refused.first()).hasSize(1)
        website.opinions -= "w4"
        settle()
        assertThat(phone.said.refused.first()).isEmpty()

        val _ = phone.said.refuse(Other(key = "w4", title = "Elsewhere", author = Website.Author))
        settle()
        assertThat(there("w4")).isEqualTo(null to true)
        phone.said.bringBack(phone.said.of(Other(key = "w4", title = "Elsewhere", author = Website.Author)).first()!!)
        settle()
        assertThat(there("w4")).isNull()
    }

    @Test
    fun `the stars of a book that the reader only told of follow the website`() = runBlocking<Unit> {
        val elsewhere = Other(key = "w4", title = "Elsewhere", author = Website.Author)
        val _ = phone.said.rate(elsewhere, 3)
        settle()
        assertThat(there("w4")).isEqualTo(3.0 to false)
        website.think("w4", 5.0)
        settle()
        assertThat(phone.said.of(elsewhere).first()!!.stars).isEqualTo(5.0)
    }

    @Test
    fun `what the reader says while the server is asked isn't lost`() = runBlocking<Unit> {
        own("War")
        rate("War", 5)
        settle()
        website.think("w1", 2.0)
        website.meanwhile = { if (it == "opinions") rate("War", 1) }
        val _ = share()
        website.meanwhile = {}
        settle()
        assertThat(here("War") to there("w1")).isEqualTo((1 to false) to (1.0 to false))
    }

    @Test
    fun `books that nobody there knows stay as they are`() = runBlocking<Unit> {
        own("Nameless")
        rate("Nameless", 5)
        settle()
        assertThat(here("Nameless")).isEqualTo(5 to false)
        assertThat(website.opinions).isEmpty()
    }
}
