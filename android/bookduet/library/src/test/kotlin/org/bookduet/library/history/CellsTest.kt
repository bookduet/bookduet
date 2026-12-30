package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.bookduet.store.Past
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The phone reads a history by the same rules as our server, whose tests read the same file. */
@RunWith(RobolectricTestRunner::class)
class CellsTest {

    private val rules = JSONObject(javaClass.getResource("/history.json")!!.readText())

    private fun each(what: String) = rules.getJSONArray(what).let { all -> List(all.length(), all::getJSONObject) }

    private fun JSONObject.text(name: String) = getString(name).takeUnless { isNull(name) }

    private fun JSONArray.texts() = List(length(), ::getString)

    @Test
    fun `a day is read however it is written, and what isn't one stays unknown`() = each("days").forEach {
        val day = dayOf(it.getString("text"), dayFirst = !it.optBoolean("monthFirst"))
        assertWithMessage("$it").that(day?.toString()).isEqualTo(it.text("day"))
    }

    @Test
    fun `one clear day tells the order of all`() {
        assertThat(dayFirstIn(sequenceOf("", "03/05/2025", "25/12/2024"))).isTrue()
        assertThat(dayFirstIn(sequenceOf("03/05/2025", "12/25/2024"))).isFalse()
        assertThat(dayFirstIn(sequenceOf("03/05/2025", "2024-12-25"))).isNull()
    }

    @Test
    fun `ratings come to our scale`() = each("stars").forEach {
        val stars = if (it.isNull("stars")) null else it.getDouble("stars")
        assertWithMessage("$it").that(starsOf(it.getString("text"), it.getInt("outOf"))).isEqualTo(stars)
    }

    @Test
    fun `an ISBN is checked, and the short one made long`() = each("isbns").forEach {
        assertWithMessage("$it").that(isbnOf(it.getString("text"))).isEqualTo(it.text("isbn"))
    }

    @Test
    fun `what a shop adds to a title goes, and tells the series`() = each("titles").forEach {
        val text = it.getString("text")
        assertWithMessage("$it").that(titleAndSeries(text)).isEqualTo(it.getString("title") to it.text("series"))
        assertWithMessage("$it").that(numberInSeries(text)?.toString()).isEqualTo(it.text("number"))
    }

    @Test
    fun `an author has the first name first`() = each("authors").forEach {
        val author = authorOf(it.getString("text"), lastFirst = it.optBoolean("lastFirst"))
        assertWithMessage("$it").that(author).isEqualTo(it.getString("author"))
    }

    @Test
    fun `a book is known again by one name`() = each("same").forEach {
        val past = Past(import = 0, title = it.getString("title"), author = it.getString("author"))
        assertWithMessage("$it").that(past.same).isEqualTo(it.getString("same"))
    }

    @Test
    fun `a book for children looks like one`() = each("children").forEach {
        val isOne = looksForChildren(it.getString("author"), it.getJSONArray("kinds").texts())
        assertWithMessage("$it").that(isOne).isEqualTo(it.getBoolean("isForChildren"))
    }
}
