package org.bookduet.screen.book

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneId
import org.bookduet.server.About
import org.bookduet.server.Offer
import org.bookduet.server.Offers
import org.bookduet.server.Rights
import org.bookduet.store.Copy
import org.bookduet.store.Reading
import org.bookduet.store.Work
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookFactsTest {
    private val work = Work(1, "Белая гвардия", "Михаил Булгаков", pages = 312, language = "ru", addedAt = 0)
    private val sound = Copy(2, 1, "home", "b", "m4b", narrator = "Алексей Борзунов")

    private fun offer(title: String? = null, narrator: String? = null) =
        Offer("shop", "Shop", "https://example.org", rights = Rights.Kept, title = title, narrator = narrator)

    @Test
    fun `another title or another narrator is another edition, and the same book in a shop is not`() {
        val offers = Offers(
            books = listOf(offer(title = "белая гвардия "), offer(title = "The White Guard"), offer()),
            audiobooks = listOf(offer(narrator = "АЛЕКСЕЙ БОРЗУНОВ"), offer(narrator = "A. N. Other"), offer())
        )
        val found = otherEditions(work, listOf(sound), offers)
        assertThat(found.map { it.offer.title ?: it.offer.narrator })
            .containsExactly("The White Guard", "A. N. Other").inOrder()
        assertThat(found.map { it.audio }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `days are the reader's own, from midnight to midnight`() {
        val zone = ZoneId.of("Europe/Amsterdam")
        fun at(text: String) = Instant.parse(text).toEpochMilli()
        fun days(from: String?, to: String) = Reading(1, startedAt = from?.let(::at), finishedAt = at(to)).days(zone)
        assertThat(days("2026-12-01T22:00:00Z", "2026-12-01T23:30:00Z")).isEqualTo(1)
        assertThat(days("2026-12-01T10:00:00Z", "2026-12-01T11:00:00Z")).isEqualTo(1)
        assertThat(days("2026-12-02T10:00:00Z", "2026-12-14T09:00:00Z")).isEqualTo(12)
        assertThat(days(null, "2026-12-14T09:00:00Z")).isNull()
    }

    @Test
    fun `long books take whole hours, short ones minutes`() {
        assertThat(readingMinutes(312)).isEqualTo(8 * 60)
        assertThat(readingMinutes(20)).isEqualTo(30)
        assertThat(readingMinutes(0)).isEqualTo(1)
    }

    @Test
    fun `the book's own facts come first, and the server fills the gaps`() {
        val told = About("k", genres = listOf("Classics"), pages = 400, year = 1925, text = "<p>Kyiv &amp; winter</p>")
        val about = work.about(told, emptyList())
        assertThat(about.pages).isEqualTo(312)
        assertThat(about.year).isEqualTo(1925)
        assertThat(about.genres).containsExactly("Classics")
        assertThat(about.text).isEqualTo("Kyiv & winter")
    }

    @Test
    fun `a description that is only markup is none`() {
        assertThat(plainAbout("<p> </p>")).isNull()
        assertThat(plainAbout("1 > 0")).isEqualTo("1 > 0")
    }
}
