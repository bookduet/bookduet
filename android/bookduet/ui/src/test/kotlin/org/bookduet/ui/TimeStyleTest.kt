package org.bookduet.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimeStyleTest {

    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    private fun text(minutes: Double, style: TimeStyle = TimeStyle.Full) =
        resources.timeText((minutes * 60_000).toLong(), style)

    @Test
    fun `hours and minutes, as short as they can be said`() {
        assertThat(text(340.0)).isEqualTo("5 h 40 min")
        assertThat(text(130.0, TimeStyle.Short)).isEqualTo("2 h 10")
        assertThat(text(360.0)).isEqualTo("6 h")
        assertThat(text(45.0, TimeStyle.Short)).isEqualTo("45 min")
        assertThat(text(760.0, TimeStyle.Short)).isEqualTo("12 h 40")
        assertThat(text(760.0, TimeStyle.Rough)).isEqualTo("13 h")
        assertThat(text(130.0, TimeStyle.Rough)).isEqualTo("2 h 10")
    }

    @Test
    fun `a few seconds are a minute, and nothing is nothing`() {
        assertThat(text(0.1)).isEqualTo("1 min")
        assertThat(text(0.0)).isEqualTo("0 min")
        assertThat(text(59.6)).isEqualTo("1 h")
    }
}
