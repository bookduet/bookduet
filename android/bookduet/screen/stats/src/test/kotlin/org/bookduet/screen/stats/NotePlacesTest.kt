package org.bookduet.screen.stats

import com.google.common.truth.Truth.assertThat
import org.bookduet.nav.To
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.junit.Test

class NotePlacesTest {

    @Test
    fun `a mark made while listening leads to its recording, another one to its page`() {
        val heard = Mark(
            "a",
            1,
            MarkKind.Bookmark,
            inAudio = true,
            at = "12000",
            fraction = 0.1,
            madeAt = 1,
            copy = 7
        )
        assertThat(placeOf(heard)).isEqualTo(To.Read(1, "12000", copy = 7, listen = true))
        assertThat(placeOf(heard.copy(inAudio = false, at = "cfi"))).isEqualTo(To.Read(1, "cfi"))
    }
}
