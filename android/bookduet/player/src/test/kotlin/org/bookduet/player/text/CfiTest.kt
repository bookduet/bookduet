package org.bookduet.player.text

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CfiTest {
    private fun at(place: String) = checkNotNull(Cfi.of("epubcfi($place)"))

    @Test
    fun `a place is in the page and the element around it, and in no other`() {
        assertThat(at("/6/4!/4/2:7") in at("/6/4")).isTrue()
        assertThat(at("/6/4!/4/2/1:7") in at("/6/4!/4/2")).isTrue()
        assertThat(at("/6/40!/4/2:7") in at("/6/4")).isFalse()
        assertThat(at("/6/4") in at("/6/4!/4/2")).isFalse()
    }
}
