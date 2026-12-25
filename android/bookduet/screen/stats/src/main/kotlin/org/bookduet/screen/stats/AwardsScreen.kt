package org.bookduet.screen.stats

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow

@Composable
internal fun AwardsScreen(
    awards: Awards?,
    tell: Boolean,
    onTell: (Boolean) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    Page("F10", stringResource(R.string.stats_awards), onBack) {
        if (awards == null) return@Page
        item {
            val earned = awards.earned.size
            Note(
                if (earned == 0) stringResource(R.string.awards_none) else {
                    pluralStringResource(R.plurals.stats_earned, earned, earned)
                }
            )
            val inRow = if (isTextLarge()) 2 else 3
            awards.earned.chunked(inRow).forEach { row ->
                Row(Modifier.padding(horizontal = Side, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                    row.forEach { EarnedAward(it, Modifier.weight(1f)) }
                    repeat(inRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item { Next(awards, go) }
        item {
            SwitchRow(stringResource(R.string.awards_tell), tell, onTell, icon = UiR.drawable.ic_alert)
        }
    }
}

@Composable
private fun EarnedAward(award: Award, modifier: Modifier) {
    Column(
        modifier.semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(2.dp),
        Alignment.CenterHorizontally
    ) {
        Icon(
            painterResource(award.what.icon),
            null,
            Modifier.padding(bottom = 6.dp).size(28.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            LocalResources.current.nameOf(award),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center
        )
        SoftText(monthText(award.on), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Next(awards: Awards, go: (To) -> Unit) {
    var toGo by rememberSaveable { mutableStateOf(false) }
    if (awards.nextBooks == null && awards.series == null) return
    Heading(stringResource(R.string.awards_next))
    awards.nextBooks?.let { next ->
        GoRow(
            pluralStringResource(R.plurals.stats_books, next, next),
            { toGo = !toGo },
            text = if (toGo) {
                stringResource(R.string.stats_to_go, next - awards.books)
            } else {
                stringResource(R.string.awards_so_far, awards.books)
            },
            icon = UiR.drawable.ic_book
        )
    }
    awards.series?.let {
        GoRow(
            it.name,
            { go(To.Series(it.name, it.author)) },
            text = stringResource(R.string.stats_of, it.read, it.of),
            icon = UiR.drawable.ic_library
        )
    }
}

@get:DrawableRes
private val AwardFor.icon: Int
    get() = when (this) {
        AwardFor.Books -> UiR.drawable.ic_book
        AwardFor.Hours -> UiR.drawable.ic_headphones
        AwardFor.DaysInRow -> UiR.drawable.ic_clock
        AwardFor.Languages -> UiR.drawable.ic_globe
        AwardFor.Series -> UiR.drawable.ic_library
        AwardFor.Night -> UiR.drawable.ic_moon
    }

internal fun Resources.nameOf(award: Award): String = when (award.what) {
    AwardFor.Books -> getQuantityString(R.plurals.stats_books, award.number, award.number)
    AwardFor.Hours -> getQuantityString(R.plurals.awards_hours, award.number, award.number)
    AwardFor.DaysInRow -> getQuantityString(R.plurals.stats_days, award.number, award.number)
    AwardFor.Languages -> getQuantityString(R.plurals.awards_languages, award.number, award.number)
    AwardFor.Series -> getString(R.string.awards_series)
    AwardFor.Night -> getString(R.string.awards_night)
}
