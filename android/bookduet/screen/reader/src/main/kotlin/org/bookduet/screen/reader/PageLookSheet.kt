package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.library.PageColours
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.TwoPages
import org.bookduet.screen.reader.look.Margins
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.screen.reader.look.PageFont
import org.bookduet.screen.reader.look.PageLook
import org.bookduet.screen.reader.look.PageSettingsModel
import org.bookduet.screen.reader.look.Papers
import org.bookduet.screen.reader.look.now
import org.bookduet.screen.reader.look.paper
import org.bookduet.screen.reader.look.title
import org.bookduet.ui.Chips
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side

/** E4: how the page looks, seen on the page behind it at once. */
@Composable
internal fun PageLookSheet(
    look: PageLook,
    fonts: List<PageFont>,
    two: TwoPages,
    model: PageSettingsModel,
    go: (To) -> Unit,
    work: Long
) {
    SheetContent("E4", stringResource(R.string.page)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val app = MaterialTheme.colorScheme.surface
            PaperRow(look.papers.now()) { model.set(Papers.choiceOn(app), it) }
            Chips(
                fonts,
                fonts.filter { it.id == look.font }.toSet(),
                { nameOf(it) },
                { model.set(PageChoices.Font, it.id) }
            )
            Stepper(
                stringResource(R.string.text_size),
                look.size.toString(),
                Step(stringResource(R.string.smaller_text), (look.size - 1).takeIf { it in PageChoices.Sizes }),
                Step(stringResource(R.string.larger_text), (look.size + 1).takeIf { it in PageChoices.Sizes })
            ) { model.set(PageChoices.Size, it) }
            Stepper(
                stringResource(R.string.line_spacing),
                stringResource(R.string.decimal, look.spacing),
                Step(stringResource(R.string.closer_lines), spacing(look.spacing - PageChoices.SpacingStep)),
                Step(stringResource(R.string.wider_lines), spacing(look.spacing + PageChoices.SpacingStep))
            ) { model.set(PageChoices.Spacing, it) }
            Stepper(
                stringResource(R.string.margins),
                stringResource(look.margins.title),
                Step(stringResource(R.string.smaller_margins), Margins.entries.getOrNull(look.margins.ordinal - 1)),
                Step(stringResource(R.string.larger_margins), Margins.entries.getOrNull(look.margins.ordinal + 1))
            ) { model.set(PageChoices.Margin, it) }
            GoRow(
                stringResource(R.string.when_unfolded),
                { go(To.TwoPages(work)) },
                value = stringResource(if (two.on) R.string.two_pages else R.string.one_wide_page)
            )
            GoRow(stringResource(R.string.more_page_settings), { go(To.PageSettings) })
        }
    }
}

private const val Tens = 10

/** Steps of a tenth, without the digits that adding tenths makes. */
private fun spacing(wanted: Double): Double? =
    (Math.round(wanted * Tens) / Tens.toDouble()).takeIf { it in PageChoices.Spacings }

/** The four papers. While the page follows the app, the one it has from there is marked. */
@Composable
private fun PaperRow(chosen: PageColours, onChoose: (PageColours) -> Unit) {
    val now = chosen.paper()
    val papers = PageColours.entries - PageColours.LikeApp
    val marked = if (chosen ==
        PageColours.LikeApp
    ) papers.first { it.paper().dark == now.dark && it != PageColours.Sepia } else chosen
    Row(
        Modifier.fillMaxWidth().selectableGroup().padding(horizontal = Side - 7.dp, vertical = 4.dp),
        Arrangement.spacedBy(4.dp)
    ) {
        papers.forEach { one ->
            Swatch(one.paper().ground, one.paper().ink, stringResource(one.title), one == marked) { onChoose(one) }
        }
    }
}

/** One step of a [Stepper]: where it goes, or null at the end. */
internal class Step<T>(val says: String, val to: T?)

@Composable
private fun <T : Any> Stepper(title: String, value: String, less: Step<T>, more: Step<T>, onStep: (T) -> Unit) {
    PlainRow(title) {
        IconButton({ less.to?.let(onStep) }, enabled = less.to != null) {
            Icon(painterResource(R.drawable.ic_minus), less.says)
        }
        Text(
            value,
            Modifier.widthIn(min = 32.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center
        )
        IconButton({ more.to?.let(onStep) }, enabled = more.to != null) {
            Icon(painterResource(UiR.drawable.ic_add), more.says)
        }
    }
}

/** As in the list of fonts. */
@Composable
internal fun nameOf(font: PageFont): String = font.name ?: stringResource(font.title)

/** E16: at once, for this book or for all of them. */
@Composable
internal fun TwoPagesSheet(two: TwoPages, onChoose: (Boolean, TwoPages.For) -> Unit) {
    SheetContent("E16", stringResource(R.string.when_unfolded)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.selectableGroup()) {
                RadioRow(stringResource(R.string.two_pages), two.on, { onChoose(true, two.from) })
                RadioRow(stringResource(R.string.one_wide_page), !two.on, { onChoose(false, two.from) })
            }
            Heading(stringResource(R.string.use_for))
            Column(Modifier.selectableGroup()) {
                TwoPages.For.entries.forEach { one ->
                    RadioRow(stringResource(nameOf(one)), one == two.from, { onChoose(two.on, one) })
                }
            }
            Note(stringResource(R.string.two_pages_note))
        }
    }
}

private fun nameOf(scope: TwoPages.For) = when (scope) {
    TwoPages.For.Now -> R.string.for_now
    TwoPages.For.Book -> R.string.for_this_book
    TwoPages.For.All -> R.string.for_all_books
}
