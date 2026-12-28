package org.bookduet.library

import com.google.common.truth.Truth.assertThat
import org.bookduet.store.Work
import org.bookduet.store.worthOf
import org.junit.Test

/** The numbers are worked through by hand. */
class ClosenessTest {

    private fun work(title: String, author: String, vararg genres: String) =
        Work(title = title, author = author, addedAt = 1, genres = genres.joinToString("\n").ifEmpty { null })

    private val last = work("Last", "Ann", "Sea", "Fiction")
    private val worth = mapOf("Sea" to 0.8, "Fiction" to 0.05)

    private fun points(book: Work, liking: Liking = Liking()) = Closeness(last, worth, liking).of(book)?.first

    @Test
    fun `a genre is worth more when fewer books have it`() {
        // ln(1000 / 10) / ln(1000) = 2/3
        assertThat(Closeness.worthOfGenre(10, 1_000)).isWithin(0.001).of(0.667)
        assertThat(Closeness.worthOfGenre(1_000, 1_000)).isEqualTo(0.0)
        assertThat(Closeness.worthOfGenre(1, 1_000)).isEqualTo(1.0)
        assertThat(Closeness.worthOfGenre(1, 1)).isEqualTo(0.0)
    }

    @Test
    fun `genres and author add up, and the strongest is the reason`() {
        assertThat(points(work("A", "Ben", "Sea"))).isWithin(0.001).of(0.8)
        assertThat(points(work("A", "Ann", "Sea"))).isWithin(0.001).of(1.8)
        val rule = Closeness(last, worth, Liking())
        assertThat(rule.of(work("A", "Ben", "Fiction", "Sea"))?.second).isEqualTo(Common.Genre("Sea"))
        assertThat(rule.of(work("A", "Ann", "Sea"))?.second).isEqualTo(Common.Author("Ann"))
    }

    @Test
    fun `a genre that nearly every book has makes no book close`() {
        assertThat(points(work("A", "Ben", "Fiction"))).isNull()
        assertThat(points(work("A", "Ben").copy(score = 5.0, ratings = 1_000_000))).isNull()
    }

    @Test
    fun `of equally close books the better loved one comes first`() {
        fun rated(score: Double, ratings: Int) = points(work("A", "Ben", "Sea").copy(worth = worthOf(score, ratings)))!!
        // Their place is (4.5 x 1,000 + 3,500) / 2,000 = 4.0, and that is 0.5 above a book nobody rated.
        assertThat(rated(4.5, 1_000)).isWithin(0.001).of(0.8 + 0.25)
        assertThat(rated(4.53, 12_691)).isGreaterThan(rated(4.8, 30))
        assertThat(rated(4.8, 30)).isGreaterThan(points(work("A", "Ben", "Sea"))!!)
    }

    @Test
    fun `a book for children is close to another one, or for who likes them`() {
        val tale = work("A", "Ben", "Sea", "Children's books")
        assertThat(points(tale)).isNull()
        assertThat(points(tale, Liking(liked = setOf("children's books")))).isNotNull()
        val afterTale = Closeness(work("Last", "Ann", "Sea", "Children's books"), worth, Liking())
        assertThat(afterTale.of(tale)).isNotNull()
    }

    @Test
    fun `the reader's taste counts`() {
        val book = work("A", "Ben", "Sea").copy(language = "de")
        assertThat(points(book, Liking(liked = setOf("ben")))).isWithin(0.001).of(1.3)
        assertThat(points(book, Liking(stars = mapOf("ben" to 4.5)))).isWithin(0.001).of(1.05)
        assertThat(points(book, Liking(stars = mapOf("ben" to 2.0)))).isNull()
        assertThat(points(book, Liking(never = setOf("sea")))).isNull()
        assertThat(points(book, Liking(never = setOf("ben")))).isNull()
        assertThat(points(book, Liking(languages = setOf("en", "ru")))).isNull()
        assertThat(points(book, Liking(languages = setOf("de")))).isWithin(0.001).of(0.8)
    }
}
