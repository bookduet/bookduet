package org.bookduet.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/** Does something, as opposed to a [GoRow], which leads somewhere. */
@Composable
fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    @DrawableRes icon: Int? = null,
    below: (@Composable () -> Unit)? = null,
    end: (@Composable RowScope.() -> Unit)? = null
) = PlainRow(title, modifier.clickable(role = Role.Button, onClick = onClick), text, icon, below = below, end = end)
