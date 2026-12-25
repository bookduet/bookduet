package org.bookduet.screen.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LicencesTest {

    @Test
    fun `components are listed once, by name, with their author and licence text`() {
        val list = """
            {
              "libraries": [
                {"uniqueId": "b:zoo", "name": "Zoo", "developers": [{"name": ""}], "organization": {"name": "Zoo Org"},
                 "licenses": ["x"]},
                {"uniqueId": "a:ant-android", "name": "ant", "developers": [{"name": "Ann"}], "licenses": ["x"]},
                {"uniqueId": "a:ant", "name": "ant", "developers": [{"name": "Ann"}], "licenses": ["x"]}
              ],
              "licenses": {"x": {"hash": "x", "name": "X licence", "content": "Do as you like."}}
            }
        """
        val licence = listOf(Licence("X licence", "Do as you like."))
        assertThat(componentsOf(list)).containsExactly(
            Component("a:ant", "ant", "Ann", licence),
            Component("b:zoo", "Zoo", "Zoo Org", licence),
        ).inOrder()
    }
}
