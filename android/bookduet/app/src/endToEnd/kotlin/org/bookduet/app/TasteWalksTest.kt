@file:Suppress("FunctionNaming")

package org.bookduet.app

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

/** What the reader does with a history from one screen to the next. */
@RunWith(AndroidJUnit4::class)
class TasteWalksTest : Checks() {

    @Test
    fun `an undone import leaves no empty screen behind`() = walk("G4") {
        tap("G4", "Use 251 books")
        tap("G12", "Undo this import")
        app.onNodeWithText("Undo it").performClick()
        expect("G2")
        tap("G2", "Back")
        expect("G1")
    }
}
