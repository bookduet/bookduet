package org.bookduet.rating.openlibrary

import com.google.common.truth.Truth.assertThat
import java.net.URLDecoder
import okhttp3.OkHttpClient
import org.bookduet.testing.RatingSiteTest
import org.junit.Test

class OpenLibraryTest : RatingSiteTest() {
    override fun site(http: OkHttpClient) = OpenLibrary(http)

    override fun knowsNothing() = answers()

    private fun answers(vararg docs: String, to: String = "") =
        server.answer("GET /openlibrary.org/search.json?q=$to", """{"docs":[${docs.joinToString(",")}]}""")

    private fun wager(ratings: String, title: String = "The Wager", author: String = "David Green") =
        """{"key":"/works/OL28W","title":"$title","author_name":["$author"],$ratings}"""

    private val asked get() = server.asked
        .map { URLDecoder.decode(it, "UTF-8").substringAfter("?q=").substringBefore('&') }

    @Test
    fun `it is asked for the name of the book, without what a shop adds to it`() {
        answers(wager(""""ratings_average":4.21,"ratings_count":159,"ratings_count_4":60"""))
        val found = find("The Wager: A Tale of Towers, Kings and Murder (Towers Book 2)", "David Green; Anna Reader")!!
        assertThat(found.value to found.ratings).isEqualTo(4.21 to 159)
        assertThat(found.address).isEqualTo("https://openlibrary.org/works/OL28W")
        assertThat(asked).containsExactly("The Wager David Green")
    }

    @Test
    fun `the number goes first, and is believed when the author agrees`() {
        answers(wager(""""ratings_average":4.2,"ratings_count":159"""))
        val other = wager(""""ratings_average":2.2,"ratings_count":9""", "Cooking", "Ann Cook")
        answers(other, to = "isbn%3A9780000000033")
        assertThat(find("The Wager", "David Green", "9780000000033")?.value).isEqualTo(4.2)
        assertThat(asked).containsExactly("isbn:9780000000033", "The Wager David Green").inOrder()
    }

    @Test
    fun `the number of a whole set isn't believed about another volume`() {
        answers(wager(""""ratings_average":4.9,"ratings_count":900""", "The Wager, Volume 1"))
        answers(to = "The+Wager")
        assertThat(find("The Wager, Volume 2", "David Green", "9780000000033")).isNull()
    }

    @Test
    fun `a translation is found by the title of its edition`() {
        val doc = """{"key":"/works/OL1W","title":"The White Tower","author_name":["Ann Black"],""" +
            """"author_alternative_name":["Анна Чёрная"],"editions":{"docs":[{"title":"Белая башня"}]},""" +
            """"ratings_average":4.0,"ratings_count":30}"""
        answers(doc)
        assertThat(find("Белая башня", "Анна Черная")?.ratings).isEqualTo(30)
    }

    @Test
    fun `another book isn't taken for it, and of two entries the one with more ratings counts`() {
        val other = wager(""""ratings_average":5,"ratings_count":900""", "The Wager Returns")
        answers(other)
        assertThat(find("The Wager", "David Green")).isNull()
        answers(other, wager(""""ratings_count":0"""), wager(""""ratings_average":4.2,"ratings_count":159"""))
        assertThat(find("The Wager", "David Green")?.ratings).isEqualTo(159)
    }

    @Test
    fun `a book nobody rated is there without ratings, and so is one of the burst of four stars`() {
        answers(wager(""""language":["eng"]"""))
        assertThat(find("The Wager", "David Green")?.ratings).isEqualTo(0)
        answers(wager(""""ratings_average":4,"ratings_count":2,"ratings_count_4":2"""))
        assertThat(find("The Wager", "David Green")?.ratings).isEqualTo(0)
        answers(wager(""""ratings_average":4.5,"ratings_count":2,"ratings_count_4":1"""))
        assertThat(find("The Wager", "David Green")?.ratings).isEqualTo(2)
    }
}
