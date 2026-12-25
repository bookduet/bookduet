package org.bookduet.screen.reader

import com.google.common.truth.Truth.assertThat
import org.bookduet.screen.reader.look.Zones
import org.junit.Test

class PartsTest {

    private fun row(zones: Zones, rightToLeft: Boolean = false) =
        listOf(0.1, 0.5, 0.9).map { partOf(it, zones, rightToLeft) }

    @Test
    fun `each choice has its parts, and the menu is always in the middle`() {
        assertThat(row(Zones.LeftMenuRight)).containsExactly(Part.Back, Part.Menu, Part.Next).inOrder()
        assertThat(row(Zones.NextOnBothSides)).containsExactly(Part.Next, Part.Menu, Part.Next).inOrder()
        assertThat(row(Zones.RightToLeft)).containsExactly(Part.Next, Part.Menu, Part.Back).inOrder()
        assertThat(
            row(Zones.LeftMenuRight, rightToLeft = true)
        ).containsExactly(Part.Next, Part.Menu, Part.Back).inOrder()
    }

    @Test
    fun `a book leads to the web or to a person, and to nothing else`() {
        assertThat(listOf("https://a.example", "HTTP://a.example", "mailto:a@b.example").all(::leadsOut)).isTrue()
        val refused = listOf(
            "javascript:alert(1)",
            "intent://a#Intent;end",
            "file:///a",
            "content://a",
            "tel:1",
            "a.html",
            ""
        )
        assertThat(refused.none(::leadsOut)).isTrue()
    }
}
