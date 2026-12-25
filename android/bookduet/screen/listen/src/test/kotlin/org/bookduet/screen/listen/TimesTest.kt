package org.bookduet.screen.listen

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.bookduet.library.Playing
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimesTest {

    private fun playing(at: Long, speed: Float = 1f) = Playing(
        1, "Book", "Author", null, false, "Two", 1,
        listOf(Playing.Chapter("One", 0), Playing.Chapter("Two", 600_000)), at, 1_800_000, speed, null
    )

    @Test
    fun `a chapter ends where the next one starts, or with the book`() {
        assertThat(playing(700_000).chapterStart).isEqualTo(600_000)
        assertThat(playing(700_000).chapterEnd).isEqualTo(1_800_000)
        assertThat(playing(100_000).copy(chapterIndex = 0).chapterEnd).isEqualTo(600_000)
    }

    @Test
    fun `what is left is told as it will take`() {
        assertThat(playing(600_000).minutesLeft).isEqualTo(20)
        assertThat(playing(600_000, 2f).minutesLeft).isEqualTo(10)
    }

    @Test
    fun `a speed has one digit after the point unless it needs two`() {
        Locale.setDefault(Locale.UK)
        assertThat(listOf(1.0, 1.2000000476837158, 1.25, 0.8).map(::speedNumber))
            .containsExactly("1.0", "1.2", "1.25", "0.8").inOrder()
    }

    @Test
    fun `languages are named in themselves`() {
        assertThat(languageName("ru")).isEqualTo("Русский")
        assertThat(languageName("en")).isEqualTo("English")
    }
}
