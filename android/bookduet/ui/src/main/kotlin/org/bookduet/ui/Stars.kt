package org.bookduet.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val Most = 5

/** The reader's own one to five stars. Tapping the last one again takes them back. */
@Composable
fun StarRow(stars: Int?, onRate: (Int?) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.selectableGroup()) {
        for (star in 1..Most) {
            IconButton(
                { onRate(star.takeIf { it != stars }) },
                Modifier.semantics {
                    role = Role.RadioButton
                    selected = star == stars
                }
            ) {
                Icon(
                    painterResource(if (star <= (stars ?: 0)) R.drawable.ic_star else R.drawable.ic_star_line),
                    pluralStringResource(R.plurals.stars, star, star),
                    Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }
}
