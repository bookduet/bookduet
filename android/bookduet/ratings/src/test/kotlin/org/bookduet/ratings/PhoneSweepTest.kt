package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.server.ScoreOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhoneSweepTest {

    private val phone = TestPhone()
    private val sites = phone.ratings

    @After
    fun close() = phone.database.close()

    private fun CoroutineScope.sweep() = PhoneSweep(
        sites, phone.keptScores(this), phone.sites(this), phone.books, phone.settings, phone.clock, this
    )

    @Test
    fun `it looks up the books nobody has seen, one by one`() = runTest {
        val (one, two) = phone.add("One", "Two", "Three")
        phone.books.setScore(two.id, 4.0, 5, at = phone.clock.millis())
        sites.scores["One"] = ScoreOf("a", 4.3, 100)
        backgroundScope.sweep().sweep()
        assertThat(sites.questions.map { part -> part.single().title }).containsExactly("Three", "One")
        assertThat(phone.books.work(one.id).first()!!.score).isEqualTo(4.3)
    }

    @Test
    fun `one a site has no answer about doesn't stop the others, and isn't tried twice`() = runTest {
        phone.add("One", "Two")
        sites.silent += "Two"
        backgroundScope.sweep().sweep()
        assertThat(sites.questions).hasSize(2)
    }

    @Test
    fun `it has enough after a few hundred, until the next day`() = runTest {
        phone.add(*Array(PhoneSweep.PerDay + 5) { "Book $it" })
        val sweep = backgroundScope.sweep()
        sweep.sweep()
        sweep.sweep()
        assertThat(sites.questions).hasSize(PhoneSweep.PerDay)
        phone.clock.pass(days = 1)
        sweep.sweep()
        assertThat(sites.questions).hasSize(PhoneSweep.PerDay + 5)
    }

    @Test
    fun `it only does so when the phone is what asks`() = runTest {
        phone.add("One")
        sites.by.value = AskedBy.Server
        backgroundScope.sweep().start()
        never { sites.questions.isNotEmpty() }
        sites.by.value = AskedBy.Phone
        eventually { sites.questions.isNotEmpty() }
    }
}
