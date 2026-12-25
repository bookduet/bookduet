package org.bookduet.ui

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SizesTest {
    @Test
    fun `sizes are as short as they can be`() {
        assertThat(listOf(0L, 500, 1_000_000, 402_000_000, 2_100_000_000).map { sizeText(it, Locale.UK) })
            .containsExactly("0 kB", "0.5 kB", "1 MB", "402 MB", "2.1 GB").inOrder()
        assertThat(sizeText(2_100_000_000, Locale.forLanguageTag("ru"))).isEqualTo("2,1 ГБ")
        assertThat(sizeNumber(124_000_000, 310_000_000, Locale.UK)).isEqualTo("124")
        assertThat(sizeNumber(900_000_000, 2_100_000_000, Locale.UK)).isEqualTo("0.9")
    }
}
