package org.bookduet.app

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import org.bookduet.nav.To

/** Shows a [To.Sheet] at the bottom, over the screen it was opened from. */
internal class Sheets(private val isSheet: (NavEntry<To>) -> Boolean) : SceneStrategy<To> {

    override fun SceneStrategyScope<To>.calculateScene(entries: List<NavEntry<To>>): Scene<To>? {
        val sheet = entries.lastOrNull()?.takeIf(isSheet) ?: return null
        return SheetScene(sheet, entries.dropLast(1), onBack)
    }
}

private class SheetScene(
    private val sheet: NavEntry<To>,
    below: List<NavEntry<To>>,
    private val onBack: () -> Unit
) : OverlayScene<To> {
    override val key: Any = sheet.contentKey
    override val entries = listOf(sheet)
    override val previousEntries = below
    override val overlaidEntries = below

    @OptIn(ExperimentalMaterial3Api::class)
    override val content: @Composable () -> Unit = {
        ModalBottomSheet(
            onBack,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) { sheet.Content() }
    }
}
