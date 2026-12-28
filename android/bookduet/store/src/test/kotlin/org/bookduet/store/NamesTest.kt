package org.bookduet.store

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The phone knows a book again by the same rules as our server, whose tests read the same file. */
@RunWith(RobolectricTestRunner::class)
class NamesTest {

    private val rules = JSONObject(javaClass.getResource("/names.json")!!.readText())

    private fun each(what: String) = rules.getJSONArray(what).let { all -> List(all.length(), all::getJSONObject) }

    @Test
    fun `a title loses what a shop adds to it`() = each("called").forEach {
        val title = it.getString("title")
        assertWithMessage(title).that(bareTitle(title)).isEqualTo(it.getString("called"))
    }

    @Test
    fun `one author is searched for`() = each("searched").forEach {
        val author = it.getString("author")
        assertWithMessage(author).that(searchedAuthor(author)).isEqualTo(it.getString("searched"))
    }

    @Test
    fun `two names are of one book only when that is sure`() = each("same").forEach {
        val (one, other) = it.getJSONArray("books").let { books -> List(books.length(), books::getJSONArray) }
        val isSure = it.getString("answer") == "sure"
        assertWithMessage(it.getString("what")).that(isSame(one, other)).isEqualTo(isSure)
        assertWithMessage(it.getString("what") + ", the other way round").that(isSame(other, one)).isEqualTo(isSure)
        // What isn't called the same is never compared.
        if (isSure) assertWithMessage(it.getString("what")).that(called(one)).isEqualTo(called(other))
    }

    private fun isSame(one: JSONArray, other: JSONArray) =
        isSameBook(one.getString(0), one.getString(1), other.getString(0), other.getString(1))

    private fun called(book: JSONArray) = calledOf(book.getString(0))

    @Test
    fun `a title loses what the shop added, and its place in its own series`() {
        fun plain(title: String, series: String? = null) = plainTitle(title, series)
        assertThat(plain("Salt: Book One of the Harbour Series")).isEqualTo("Salt")
        assertThat(plain("Time of Silence: Hunter 2 – Now a major Netflix show", "The Hunter"))
            .isEqualTo("Time of Silence")
        assertThat(plain("Magick: Edgar Bloom Book 3", "Edgar Bloom")).isEqualTo("Magick")
        assertThat(plain("Magick: Edgar Bloom Book 3")).isEqualTo("Magick: Edgar Bloom Book 3")
        assertThat(plain("Harbour 42: Low Water", "Harbour 42")).isEqualTo("Harbour 42: Low Water")
        assertThat(plain("Reef: Omnibus Edition", "The Reef Chronicles")).isEqualTo("Reef: Omnibus Edition")
    }
}
