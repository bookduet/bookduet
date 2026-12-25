package org.bookduet.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import org.bookduet.nav.To

/** From here on there is room for a list and a book: an unfolded phone, or a tablet. */
private val Wide = 700.dp

@Composable
internal fun isWide(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= Wide

/** Shows a book beside the list it was opened from. [listOf] says where that is in a trail of so many places. */
internal class Beside(private val listOf: (Int) -> Int?) : SceneStrategy<To> {

    override fun SceneStrategyScope<To>.calculateScene(entries: List<NavEntry<To>>): Scene<To>? {
        val list = listOf(entries.size) ?: return null
        return TwoPanes(entries[list], entries.last(), entries.dropLast(1))
    }
}

private data class TwoPanes(
    private val list: NavEntry<To>,
    private val book: NavEntry<To>,
    override val previousEntries: List<NavEntry<To>>
) : Scene<To> {
    // The list stays where it is while one book takes the place of another.
    override val key: Any get() = list.contentKey
    override val entries get() = listOf(list, book)

    override val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) { list.Content() }
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight()) { book.Content() }
        }
    }
}
