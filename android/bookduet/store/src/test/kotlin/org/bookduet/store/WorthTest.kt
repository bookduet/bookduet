package org.bookduet.store

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The phone puts books in the same order as our server, whose tests read the same file. */
@RunWith(RobolectricTestRunner::class)
class WorthTest {

    @Test
    fun `it says the same as our server`() {
        val cases = JSONObject(javaClass.getResource("/score.json")!!.readText()).getJSONArray("worth")
        val all = List(cases.length(), cases::getJSONObject)
        all.forEach { case ->
            assertWithMessage(case.getString("what")).that(worthOf(case.getDouble("score"), case.getInt("ratings")))
                .isWithin(0.0001).of(case.getDouble("worth"))
        }
        assertThat(all.map { it.getDouble("worth") }).isInOrder(reverseOrder<Double>())
    }
}
