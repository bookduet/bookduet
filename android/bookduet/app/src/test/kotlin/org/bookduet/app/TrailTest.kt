package org.bookduet.app

import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.entryProvider
import com.google.common.truth.Truth.assertThat
import org.bookduet.nav.LibraryPart
import org.bookduet.nav.To
import org.junit.Test

class TrailTest {
    private val entries = entryProvider<To> {
        entry<To.Read> {}
        entry<To.PageLook> {}
    }

    @Test
    fun `only a sheet on top is shown as a sheet`() {
        val trail = Trail(mutableStateListOf(To.Home, To.Read(1), To.PageLook(1)))

        assertThat(trail.isSheet(entries(To.PageLook(1)))).isTrue()
        assertThat(trail.isSheet(entries(To.Read(1)))).isFalse()

        trail.back()
        assertThat(trail.isSheet(entries(To.PageLook(1)))).isFalse()
    }

    @Test
    fun `a list is above all lists, and what was open before isn't under it`() {
        val trail = Trail(mutableStateListOf(To.Home, To.NotMyTaste))
        trail.to(To.Library(list = 7))
        trail.back()
        assertThat(trail.stack).containsExactly(To.Home, To.Library(LibraryPart.Lists)).inOrder()
    }

    @Test
    fun `the page of a book is on the trail once, whatever it is asked for`() {
        val trail = Trail(mutableStateListOf(To.Home, To.Read(1), To.Devices(1)))

        trail.to(To.Read(1, listen = true))
        assertThat(trail.stack).containsExactly(To.Home, To.Read(1, listen = true)).inOrder()

        trail.to(To.Read(2))
        assertThat(trail.stack).hasSize(3)
    }
}
