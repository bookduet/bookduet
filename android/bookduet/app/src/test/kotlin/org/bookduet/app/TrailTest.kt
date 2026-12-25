package org.bookduet.app

import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.entryProvider
import com.google.common.truth.Truth.assertThat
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
}
