package org.bookduet.screen.listen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.bookduet.ui.Chips
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.speedText

/** [forAll] null hides the switch: there is no book to have a speed of its own. */
@Composable
fun SpeedSheet(speed: Double, onSpeed: (Double) -> Unit, forAll: Boolean?, onForAll: (Boolean) -> Unit) {
    var moved by remember(speed) { mutableStateOf(speed) }
    val title = stringResource(R.string.speed_title)
    val said = speedText(moved)
    SheetContent("E12", null) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Side),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(said, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineMedium)
        }
        Slider(
            moved.toFloat(),
            { moved = (it / Step).roundToInt() * StepExact },
            Modifier.padding(horizontal = Side, vertical = 8.dp).semantics {
                contentDescription = title
                stateDescription = said
            },
            valueRange = Slowest..Fastest,
            onValueChangeFinished = { onSpeed(moved) }
        )
        Chips(Usual, setOf(moved), { speedText(it) }, onSpeed, wrap = true)
        if (forAll !=
            null
        ) SwitchRow(stringResource(R.string.one_speed), forAll, onForAll, Modifier.padding(top = 8.dp))
    }
}

private val Usual = listOf(0.8, 1.0, 1.2, 1.5, 2.0)
private const val Slowest = 0.5f
private const val Fastest = 3f
private const val Step = 0.05f
private const val StepExact = 0.05
