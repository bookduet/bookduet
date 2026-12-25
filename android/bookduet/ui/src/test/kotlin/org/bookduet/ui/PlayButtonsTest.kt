package org.bookduet.ui

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test

class PlayButtonsTest {

    @Test
    fun `a speed has one digit after the point unless it needs two`() {
        Locale.setDefault(Locale.UK)
        assertThat(listOf(1.0, 1.2000000476837158, 1.25, 0.8).map(::speedNumber))
            .containsExactly("1.0", "1.2", "1.25", "0.8").inOrder()
    }
}
