package org.bookduet.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DuetAppTest {

    @get:Rule
    val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun `it opens on an empty home without asking anything`() {
        app.onNodeWithText("Home").assertIsSelected()
        app.onNodeWithText("No books yet").assertIsDisplayed()
    }

    /** The licences of Lirelle and BookOrbit ask for this. */
    @Test
    fun `the notices and the licence texts can be reached`() {
        app.onNodeWithText("More").performClick()
        app.onNodeWithText("Help and about").performClick()
        app.onNodeWithText("Powered by BookOrbit").performScrollTo().assertIsDisplayed()
        app.onNodeWithText("Licences").performScrollTo().performClick()
        val list = app.onNode(hasScrollToNodeAction())
        app.waitUntil(5_000) { app.onAllNodes(hasText("Android", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        list.performScrollToNode(hasText("Lirelle"))
        app.onNodeWithText("Lirelle").performClick()
        app.onNodeWithText("TERMS AND CONDITIONS", substring = true).assertExists()

        repeat(3) { app.onNodeWithContentDescription("Back").performClick() }
        app.onNodeWithText("Help and about").assertIsDisplayed()
    }
}
