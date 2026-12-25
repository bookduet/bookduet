package org.bookduet.screen.reader.look

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.screen.reader.Part
import org.bookduet.screen.reader.R
import org.bookduet.screen.reader.partOf
import org.bookduet.ui.Page
import org.bookduet.ui.RadioRow
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** H10: the page in small, with what a tap does in each part of it. It can be tried. */
@Composable
internal fun TapZonesScreen(chosen: Zones, onChoose: (Zones) -> Unit, onBack: () -> Unit) {
    var tried by remember(chosen) { mutableStateOf<Part?>(null) }
    Page("H10", stringResource(R.string.tap_zones), onBack) {
        item { Preview(chosen, tried) { tried = it } }
        items(Zones.entries.size) { index ->
            val one = Zones.entries[index]
            RadioRow(
                stringResource(one.title),
                one == chosen,
                { onChoose(one) },
                text = one.about?.let { stringResource(it) }
            )
        }
    }
}

/** The middles of the three parts, from the left. */
private val Middles = listOf(0.15, 0.5, 0.85)
private val Widths = listOf(0.3f, 0.4f, 0.3f)

@Composable
private fun Preview(zones: Zones, tried: Part?, onTry: (Part) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.widthIn(max = 260.dp).fillMaxWidth().height(300.dp).clip(MaterialTheme.shapes.medium)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
        ) {
            Middles.forEachIndexed { index, middle ->
                val part = partOf(middle, zones, rightToLeft = false)
                val ground = when (part) {
                    tried -> MaterialTheme.colorScheme.primaryContainer
                    Part.Menu -> MaterialTheme.colorScheme.surface
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                Column(
                    Modifier.weight(Widths[index]).fillMaxHeight().background(ground).clickable { onTry(part) }
                        .padding(4.dp),
                    Arrangement.Center,
                    Alignment.CenterHorizontally
                ) {
                    Text(stringResource(nameOf(part)), style = MaterialTheme.typography.titleSmall)
                    if (index == 1) SoftText(stringResource(R.string.try_here), textAlign = TextAlign.Center)
                }
            }
        }
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            SoftText(tried?.let { stringResource(R.string.tried, stringResource(nameOf(it))) }.orEmpty())
        }
    }
}

@StringRes
private fun nameOf(part: Part) = when (part) {
    Part.Back -> R.string.zone_back
    Part.Menu -> R.string.zone_menu
    Part.Next -> R.string.zone_next
}
