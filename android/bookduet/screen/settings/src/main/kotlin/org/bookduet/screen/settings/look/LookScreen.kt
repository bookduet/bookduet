package org.bookduet.screen.settings.look

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.library.PageColours
import org.bookduet.screen.settings.R
import org.bookduet.ui.Accent
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.Heading
import org.bookduet.ui.Look
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow
import org.bookduet.ui.colour
import org.bookduet.ui.isDark
import org.bookduet.ui.pageOf

@Composable
fun LookScreen(
    shown: Appearance.Shown,
    pageInDark: PageColours,
    pageInLight: PageColours,
    onLook: (Look) -> Unit,
    onTrueBlack: (Boolean) -> Unit,
    onAccent: (Accent) -> Unit,
    onPage: (dark: Boolean, PageColours) -> Unit,
    onBack: () -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val dark = shown.look.isDark()
    Page("H2", stringResource(R.string.look), onBack) {
        item { Heading(stringResource(R.string.look_app)) }
        item {
            Tiles {
                Look.entries.forEach { look ->
                    Tile(stringResource(look.title), pageOf(look, shown.trueBlack), look == shown.look) { onLook(look) }
                }
            }
        }
        item {
            SwitchRow(stringResource(R.string.look_black), shown.trueBlack, onTrueBlack, icon = UiR.drawable.ic_moon)
        }
        item { Heading(stringResource(R.string.look_colour)) }
        item {
            Tiles {
                Accent.entries.forEach { accent ->
                    val colour = SolidColor(accent.colour(dark))
                    Tile(stringResource(accent.title), colour, accent == shown.accent) { onAccent(accent) }
                }
            }
        }
        item { Heading(stringResource(R.string.look_page)) }
        item {
            ValueRow(stringResource(R.string.look_page_dark), stringResource(pageInDark.title), { choosing = true })
            ValueRow(stringResource(R.string.look_page_light), stringResource(pageInLight.title), { choosing = false })
        }
    }
    choosing?.let { inDark ->
        ChoiceSheet(
            stringResource(if (inDark) R.string.look_page_dark_title else R.string.look_page_light_title),
            PageColours.entries,
            if (inDark) pageInDark else pageInLight,
            { stringResource(it.title) },
            { onPage(inDark, it) },
            onClose = { choosing = null }
        )
    }
}

@Composable
private fun Tiles(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Side - TileSpace).selectableGroup(),
    content = content
)

/** A little of what is chosen, with its name below. */
@Composable
private fun RowScope.Tile(title: String, colour: Brush, chosen: Boolean, onChoose: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.weight(1f).clip(shape).selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .padding(TileSpace),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally
    ) {
        val ring = if (chosen) Modifier.border(2.dp, colours.primary, shape) else Modifier
        Box(
            Modifier.fillMaxWidth().then(ring).padding(4.dp).height(44.dp).clip(MaterialTheme.shapes.small)
                .background(colour).border(1.dp, colours.outlineVariant, MaterialTheme.shapes.small)
        )
        Text(
            title,
            color = if (chosen) colours.primary else colours.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (chosen) FontWeight.SemiBold else null,
            textAlign = TextAlign.Center
        )
    }
}

private val TileSpace = 4.dp
private const val Middle = 0.5f

private fun pageOf(look: Look, trueBlack: Boolean): Brush = when (look) {
    Look.Dark -> SolidColor(pageOf(dark = true, trueBlack))
    Look.Light -> SolidColor(pageOf(dark = false))
    Look.LikePhone -> halves(pageOf(dark = false), pageOf(dark = true, trueBlack))
}

private fun halves(one: Color, other: Color) = Brush.linearGradient(
    0f to one,
    Middle to one,
    Middle to other,
    1f to other
)

@get:StringRes
internal val Look.title: Int
    get() = when (this) {
        Look.Dark -> R.string.look_dark
        Look.Light -> R.string.look_light
        Look.LikePhone -> R.string.look_like_phone
    }

@get:StringRes
private val Accent.title: Int
    get() = when (this) {
        Accent.Pine -> R.string.look_pine
        Accent.Ink -> R.string.look_ink
        Accent.Plum -> R.string.look_plum
        Accent.Clay -> R.string.look_clay
    }

@get:StringRes
private val PageColours.title: Int
    get() = when (this) {
        PageColours.LikeApp -> R.string.look_same_as_app
        PageColours.White -> R.string.look_white
        PageColours.Sepia -> R.string.look_sepia
        PageColours.Grey -> R.string.look_grey
        PageColours.Dark -> R.string.look_dark
        PageColours.Black -> R.string.look_page_black
    }
