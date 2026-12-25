package org.bookduet.screen.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.bookduet.screen.reader.look.Markers
import org.bookduet.ui.R as UiR

private val MarkerNames = listOf(R.string.teal, R.string.amber, R.string.pink, R.string.blue)

/** The four colours of a highlight. */
@Composable
internal fun Colours(chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.selectableGroup()) {
        Markers.forEachIndexed { number, colour ->
            Swatch(colour, Color.White, stringResource(MarkerNames[number]), number == chosen, { onChoose(number) })
        }
    }
}

/** A round of [colour] to choose. [ink] is what shows on it. */
@Composable
internal fun Swatch(colour: Color, ink: Color, says: String, chosen: Boolean, onChoose: () -> Unit) {
    Box(
        Modifier.size(48.dp).selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .semantics { contentDescription = says },
        Alignment.Center
    ) {
        val line = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        Box(
            Modifier.size(34.dp).background(colour, CircleShape).border(if (chosen) 3.dp else 1.dp, line, CircleShape),
            Alignment.Center
        ) {
            if (chosen) Icon(painterResource(UiR.drawable.ic_check), null, Modifier.size(18.dp), tint = ink)
        }
    }
}
