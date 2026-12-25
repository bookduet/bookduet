package org.bookduet.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class PartsTest {

    @get:Rule
    val screen = createComposeRule()

    @Test
    fun `titles are headings, which a screen reader can jump to`() {
        screen.setContent {
            TopBar("Bar")
            EmptyScreen(R.drawable.ic_book, "Nothing", "Why")
        }
        listOf("Bar", "Nothing").forEach {
            screen.onNodeWithText(it).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
    }

    @Test
    fun `percentages are what is read, never less for how computers count`() {
        val all = (0..100).map { it / 100.0 } + 0.999
        val said = mutableListOf<String>()
        screen.setContent { all.forEach { said += percentText(it) } }
        screen.waitForIdle()
        assertThat(said).isEqualTo((0..100).map { "$it%" } + "99%")
    }

    @Test
    fun `without a browser a link shows its address`() {
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalArgumentException("Can't open $uri.")
        }
        screen.setContent {
            CompositionLocalProvider(LocalUriHandler provides noBrowser) {
                val open = linkOpener()
                GoRow("Go", { open("https://example.org") })
            }
        }
        screen.onNodeWithText("Go").performClick()
        assertThat(ShadowToast.getTextOfLatestToast()).contains("https://example.org")
    }
}
