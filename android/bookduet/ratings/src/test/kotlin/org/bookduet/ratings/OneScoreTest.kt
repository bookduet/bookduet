package org.bookduet.ratings

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The phone does the same sum as our server, whose tests read the same file. */
@RunWith(RobolectricTestRunner::class)
class OneScoreTest {

    private val rules = JSONObject(javaClass.getResource("/score.json")!!.readText())

    private fun JSONArray.objects() = List(length(), ::getJSONObject)

    private fun scaleOf(site: String): Scale = rules.getJSONObject("scales").getJSONObject(site).run {
        Scale(getDouble("usual"), getDouble("apart"), getDouble("voters"), getDouble("floor"), getDouble("trust"))
    }

    @Test
    fun `it says the same as our server`() = rules.getJSONArray("cases").objects().forEach { case ->
        val marks = case.getJSONArray("marks").objects()
            .map { Mark(scaleOf(it.getString("source")), it.getDouble("value"), it.getInt("ratings")) }
        val expected = if (case.isNull("score")) null else case.getDouble("score")
        assertWithMessage(case.getString("what")).that(scoreOf(marks)).isEqualTo(expected)
    }

    @Test
    fun `a half goes up, as it does in the language of our server`() {
        assertThat(onOurScale(Mark(scaleOf("openlibrary"), 4.125, 1))).isEqualTo(4.13)
    }
}
