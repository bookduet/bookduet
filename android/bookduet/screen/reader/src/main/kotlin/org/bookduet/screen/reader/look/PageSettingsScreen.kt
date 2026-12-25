package org.bookduet.screen.reader.look

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.bookduet.library.PageColours
import org.bookduet.nav.To
import org.bookduet.screen.reader.R
import org.bookduet.screen.reader.nameOf
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SwitchRow

/** Which short choice is open over H3. */
private enum class Asked { Volume, TwoPages, Bottom, Paper, Turning }

/** H3 */
@Composable
internal fun PageSettingsScreen(
    now: PageSettings,
    model: PageSettingsModel,
    onAddFont: () -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    var asked by rememberSaveable { mutableStateOf<Asked?>(null) }
    Page("H3", stringResource(R.string.page), onBack) {
        item { Heading(stringResource(R.string.turning)) }
        item { Row(R.string.tap_zones, stringResource(now.zones.title)) { go(To.TapZones) } }
        item { Row(R.string.volume_keys, stringResource(now.volume.title)) { asked = Asked.Volume } }
        item { Row(R.string.pages_or_scroll, stringResource(turning(now.look.scroll))) { asked = Asked.Turning } }
        item { Heading(stringResource(R.string.layout)) }
        item { Row(R.string.two_when_unfolded, stringResource(onOff(now.twoPages))) { asked = Asked.TwoPages } }
        item { Row(R.string.bottom_line, stringResource(now.bottom.title)) { asked = Asked.Bottom } }
        item { SwitchRow(stringResource(R.string.justify), now.look.justify, { model.set(PageChoices.Justify, it) }) }
        item { SwitchRow(stringResource(R.string.hyphens), now.look.hyphens, { model.set(PageChoices.Hyphens, it) }) }
        item { Heading(stringResource(R.string.light)) }
        item { Row(R.string.page_colours, stringResource(now.look.papers.now().title)) { asked = Asked.Paper } }
        item { Light(now, model) }
        item { Heading(stringResource(R.string.fonts)) }
        item { Row(R.string.font, nameOf(now.font)) { go(To.Fonts) } }
        item { PlainAction(R.string.add_font, onAddFont) }
        item { Heading(stringResource(R.string.words)) }
        item {
            val languages = if (now.languages == 0) {
                stringResource(R.string.none)
            } else {
                pluralStringResource(R.plurals.languages, now.languages, now.languages)
            }
            Row(R.string.dictionary, languages) { go(To.Dictionaries) }
        }
    }
    asked?.let { Choices(it, now, model) { asked = null } }
}

@Composable
private fun Row(@StringRes title: Int, value: String, onClick: () -> Unit) =
    GoRow(stringResource(title), onClick, value = value)

@Composable
private fun PlainAction(@StringRes title: Int, onClick: () -> Unit) =
    GoRow(stringResource(title), onClick, icon = UiR.drawable.ic_add)

@Composable
private fun Light(now: PageSettings, model: PageSettingsModel) {
    val asPhone = now.brightness < 0
    SwitchRow(stringResource(R.string.bright_as_phone), asPhone, {
        model.set(PageChoices.Brightness, if (it) PhoneBrightness else Half)
    })
    if (!asPhone) {
        val says = stringResource(R.string.brightness)
        PlainRow(says, end = {
            Slider(
                now.brightness.toFloat(),
                { model.set(PageChoices.Brightness, it.toDouble()) },
                Modifier.weight(2f).padding(start = Side).semantics { contentDescription = says },
                valueRange = Darkest..1f
            )
        })
    }
    SwitchRow(
        stringResource(R.string.brightness_by_edge),
        now.look.brightnessByEdge,
        { model.set(PageChoices.BrightnessByEdge, it) },
        text = stringResource(R.string.brightness_by_edge_text)
    )
}

private const val Half = 0.5
private const val Darkest = 0.01f

@Composable
private fun Choices(asked: Asked, now: PageSettings, model: PageSettingsModel, onClose: () -> Unit) = when (asked) {
    Asked.Volume -> ChoiceSheet(
        stringResource(R.string.volume_keys),
        VolumeKeys.entries,
        now.volume,
        { stringResource(it.title) },
        { model.set(PageChoices.Volume, it) },
        onClose
    )
    Asked.TwoPages -> ChoiceSheet(
        stringResource(R.string.two_when_unfolded),
        listOf(true, false),
        now.twoPages,
        { stringResource(onOff(it)) },
        { model.set(PageChoices.TwoPages, it) },
        onClose
    )
    Asked.Bottom -> ChoiceSheet(
        stringResource(R.string.bottom_line),
        BottomLine.entries,
        now.bottom,
        { stringResource(it.title) },
        { model.set(PageChoices.Bottom, it) },
        onClose
    )
    Asked.Paper -> {
        val app = MaterialTheme.colorScheme.surface
        ChoiceSheet(
            stringResource(R.string.page_colours),
            PageColours.entries,
            now.look.papers.now(),
            { stringResource(it.title) },
            { model.set(Papers.choiceOn(app), it) },
            onClose
        )
    }
    Asked.Turning -> ChoiceSheet(
        stringResource(R.string.pages_or_scroll),
        listOf(false, true),
        now.look.scroll,
        { stringResource(turning(it)) },
        { model.set(PageChoices.Scroll, it) },
        onClose
    )
}

private fun onOff(on: Boolean) = if (on) R.string.on else R.string.off

private fun turning(scroll: Boolean) = if (scroll) R.string.scrolling else R.string.page_by_page
