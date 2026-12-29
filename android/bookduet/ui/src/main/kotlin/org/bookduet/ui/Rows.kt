package org.bookduet.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** What can't be used now, as Material shows it. */
const val Faded = 0.38f

/** The parts a row can start and end with, around a title and a line of text. The whole row is one thing to tap. */
@Composable
fun PlainRow(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    @DrawableRes icon: Int? = null,
    start: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    end: (@Composable RowScope.() -> Unit)? = null
) {
    val faded = Modifier.alpha(if (enabled) 1f else Faded)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Side, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        start?.invoke()
        if (icon != null) {
            val tint = if (enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current
            Icon(painterResource(icon), null, faded, tint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, faded, style = MaterialTheme.typography.titleMedium)
            if (text != null) SoftText(text)
            below?.invoke()
        }
        end?.invoke(this)
    }
}

/**
 * Leads to a screen, and may say what is there: "Look  Dark >". When it can't lead there it is grey and says [whyNot].
 */
@Composable
fun GoRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    value: String? = null,
    @DrawableRes icon: Int? = null,
    whyNot: String? = null
) {
    if (whyNot != null) {
        val off = modifier.clickable(enabled = false, role = Role.Button) {}
        return PlainRow(title, off, whyNot, icon, enabled = false)
    }
    val below = isLargeText
    val lines = if (below) listOfNotNull(text, value).joinToString("\n").ifEmpty { null } else text
    PlainRow(title, modifier.clickable(role = Role.Button, onClick = onClick), lines, icon) {
        if (value != null && !below) SoftText(value)
        Icon(painterResource(R.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SwitchRow(
    title: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    @DrawableRes icon: Int? = null
) {
    PlainRow(title, modifier.toggleable(on, role = Role.Switch, onValueChange = onChange), text, icon) {
        Switch(on, onCheckedChange = null)
    }
}

/** One of several. When it can't be chosen it is grey and says [whyNot], and [end] can still be tapped. */
@Composable
fun RadioRow(
    title: String,
    chosen: Boolean,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    whyNot: String? = null,
    below: (@Composable () -> Unit)? = null,
    end: (@Composable RowScope.() -> Unit)? = null
) {
    val enabled = whyNot == null
    PlainRow(
        title,
        modifier.selectable(chosen, enabled = enabled, role = Role.RadioButton, onClick = onChoose),
        whyNot ?: text,
        start = { RadioButton(chosen, onClick = null, enabled = enabled) },
        below = below,
        enabled = enabled,
        end = end
    )
}

@Composable
fun TickRow(
    title: String,
    ticked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    end: (@Composable RowScope.() -> Unit)? = null
) {
    PlainRow(
        title,
        modifier.toggleable(ticked, role = Role.Checkbox, onValueChange = onChange),
        text,
        start = { Checkbox(ticked, onCheckedChange = null) },
        end = end
    )
}

/** For a group of which only some are ticked. */
@Composable
fun GroupTick(state: ToggleableState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TriStateCheckbox(state, onClick, modifier)
}

/** A setting and its value; tapping lets one choose another. */
@Composable
fun ValueRow(title: String, value: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val tap = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Row(
        modifier.fillMaxWidth().then(tap).heightIn(min = 48.dp).padding(horizontal = Side, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isLargeText) {
            Column(Modifier.weight(1f)) {
                SoftText(title)
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
        } else {
            SoftText(title, Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Whether a title and a value no longer fit beside each other without breaking a word. */
private val isLargeText: Boolean
    @Composable get() = LocalDensity.current.fontScale > LargeText

private const val LargeText = 1.5f

/** A word that does something at the end of a row or a heading. */
@Composable
fun LinkText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier) { Text(text) }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, end: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 40.dp)
            .padding(start = Side, end = if (end == null) Side else 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            overflow = TextOverflow.Ellipsis,
            maxLines = 2
        )
        end?.invoke(this)
    }
}

/** Something to know, below what it is about. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    SoftText(text, modifier.padding(horizontal = Side, vertical = 10.dp))
}
