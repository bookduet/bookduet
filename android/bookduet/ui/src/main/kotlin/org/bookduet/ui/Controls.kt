package org.bookduet.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one thing to do here. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null
) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled) { ButtonContent(text, icon) }
}

/** Another thing one can do. */
@Composable
fun SoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null
) {
    FilledTonalButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled) { ButtonContent(text, icon) }
}

@Composable
private fun ButtonContent(text: String, @DrawableRes icon: Int?) {
    if (icon != null) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
    }
    Text(text)
}

/** An icon to tap. [says] is what a screen reader says, and what the end-to-end tests look for. */
@Composable
fun IconAction(@DrawableRes icon: Int, says: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier) { Icon(painterResource(icon), says) }
}

/** What one can choose from, in one line that scrolls or, with [wrap], over several. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(
    all: List<T>,
    chosen: Set<T>,
    name: @Composable (T) -> String,
    onTap: (T) -> Unit,
    modifier: Modifier = Modifier,
    wrap: Boolean = false
) {
    val chips: @Composable () -> Unit = {
        all.forEach { FilterChip(it in chosen, { onTap(it) }, { Text(name(it)) }) }
    }
    if (wrap) {
        FlowRow(modifier.padding(horizontal = Side), Arrangement.spacedBy(8.dp)) { chips() }
    } else {
        Row(
            modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Side),
            Arrangement.spacedBy(8.dp)
        ) { chips() }
    }
}

/** What one could choose from if something wasn't missing: grey, each with a lock that [says] so. All lead to why. */
@Composable
fun LockedChips(all: List<String>, says: String, onTap: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Side),
    Arrangement.spacedBy(8.dp)
) {
    val grey = MaterialTheme.colorScheme.onSurface.copy(alpha = Faded)
    val colors = FilterChipDefaults.filterChipColors(labelColor = grey, iconColor = grey)
    all.forEach { name ->
        FilterChip(false, onTap, { Text(name) }, colors = colors, leadingIcon = {
            Icon(painterResource(R.drawable.ic_lock), says, Modifier.size(FilterChipDefaults.IconSize))
        })
    }
}

private val Fitting = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp)

/** Two to four sides of one screen. */
@Composable
fun <T> Segments(
    all: List<T>,
    open: T,
    name: @Composable (T) -> String,
    onOpen: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp)) {
        all.forEachIndexed { index, one ->
            SegmentedButton(
                one == open,
                { onOpen(one) },
                SegmentedButtonDefaults.itemShape(index, all.size),
                icon = {}
            ) {
                // Large text shrinks here rather than lose its last letters.
                Text(name(one), autoSize = Fitting, maxLines = 1)
            }
        }
    }
}

/** The parts of one screen, as tabs under its title. */
@Composable
fun <T> Tabs(
    all: List<T>,
    open: T,
    name: @Composable (T) -> String,
    onOpen: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    PrimaryScrollableTabRow(all.indexOf(open), modifier.fillMaxWidth(), edgePadding = 8.dp) {
        all.forEach { Tab(it == open, { onOpen(it) }, text = { Text(name(it)) }) }
    }
}

/** Looks like a search field and leads to the search screen. */
@Composable
fun SearchDoor(hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_search), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            SoftText(hint)
        }
    }
}

/** A field to search what is on this screen. */
@Composable
fun SearchField(text: String, hint: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        text,
        onChange,
        modifier.fillMaxWidth(),
        placeholder = { Text(hint) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = {
            if (text.isNotEmpty()) IconAction(R.drawable.ic_close, stringResource(R.string.clear), { onChange("") })
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium
    )
}
