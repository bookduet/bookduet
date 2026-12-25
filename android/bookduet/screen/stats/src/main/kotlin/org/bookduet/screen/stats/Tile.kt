package org.bookduet.screen.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.bookduet.ui.Card
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** One number and what it is, to tap for more. */
internal data class Tile(val number: String, val what: String, val onClick: () -> Unit)

/** Two beside each other. */
@Composable
internal fun Tiles(tiles: List<Tile>) {
    Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                pair.forEach { OneTile(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun OneTile(tile: Tile, modifier: Modifier) {
    Card(modifier.fillMaxHeight()) {
        Column(
            Modifier.clickable(role = Role.Button, onClick = tile.onClick).said("${tile.number} ${tile.what}")
                .heightIn(min = 56.dp).padding(14.dp)
        ) {
            Text(tile.number, style = MaterialTheme.typography.titleLarge)
            SoftText(tile.what)
        }
    }
}

/** The number a screen is about, with a remark at its side. */
@Composable
internal fun BigNumber(number: String, beside: String?) {
    Row(
        Modifier.fillMaxWidth().padding(start = Side, end = Side, top = 16.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically
    ) {
        Text(
            number,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall
        )
        if (beside != null) SoftText(beside)
    }
}

/** Whether the reader's text is so large that names no longer fit in narrow columns. */
@Composable
internal fun isTextLarge(): Boolean = LocalDensity.current.fontScale >= LargeText

private const val LargeText = 1.5f
