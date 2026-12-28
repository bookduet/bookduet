package org.bookduet.screen.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.bookduet.ratings.Rating
import org.bookduet.server.ScoreDetails
import org.bookduet.ui.ActionRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.StarRow
import org.bookduet.ui.lengthText
import org.bookduet.ui.numberText
import org.bookduet.ui.ratingsText
import org.bookduet.ui.scoreText

/** D3, or D13 when nobody rated the book. */
@Composable
internal fun ScoresScreen(state: ScoresState?, taps: ScoresTaps) {
    val details = state?.details
    Page(if (state?.isUnrated == true) "D13" else "D3", stringResource(R.string.ratings), taps.onBack) {
        when {
            state == null -> return@Page item { Busy() }
            details != null -> behind(details, taps)
            state.isUnrated -> whyUnrated(state.why, taps)
            state.isComing -> item { Busy() }
            state.rating is Rating.Known -> Unit
            else -> item { Box(Modifier.padding(horizontal = Side)) { RatingDoor(state.rating, taps.ways) } }
        }
        if (state.isOld) item {
            ServerSilent(taps.onAgain, state.why.byPhone)
        }
        item {
            Heading(stringResource(R.string.yours))
            StarRow(state.stars, taps.onRate, Modifier.padding(horizontal = 12.dp))
        }
        if (state.isUnrated && state.why.canAsk) item { AskAgain(state.why.isAsking, taps.onAskAgain) }
    }
}

private fun LazyListScope.behind(details: ScoreDetails, taps: ScoresTaps) {
    item { InAll(details) }
    details.sources.forEach { site -> item(key = site.id) { Site(site, taps.onSite) } }
    item { Note(stringResource(R.string.same_scale)) }
    if (details.narrations.isNotEmpty()) item { Heading(stringResource(R.string.narrators)) }
    details.narrations.forEach { one -> item { Narration(one) } }
}

@Composable
internal fun ServerSilent(onAgain: () -> Unit, byPhone: Boolean = false) {
    Note(stringResource(if (byPhone) R.string.no_answer_about_ratings else R.string.server_silent))
    LinkText(stringResource(R.string.try_again), onAgain, Modifier.padding(start = 8.dp))
}

@Composable
private fun InAll(details: ScoreDetails) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 12.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically
) {
    Text(scoreText(details.score), style = MaterialTheme.typography.displayMedium)
    Column {
        val ratings =
            pluralStringResource(R.plurals.all_ratings, details.ratings, numberText(details.ratings))
        val from = pluralStringResource(
            R.plurals.from_sources,
            details.sources.size,
            ratings,
            numberText(details.sources.size)
        )
        SoftText(from + "\n" + stringResource(R.string.typical, scoreText(details.typical)))
    }
}

/** What the site itself says, and at the end the same on our scale. */
@Composable
private fun Site(site: ScoreDetails.OfSource, onSite: (String) -> Unit) {
    val own = stringResource(
        R.string.of_most,
        NumberFormat.getInstance().format(site.value),
        numberText(site.outOf),
        ratingsText(site.ratings)
    )
    val address = site.address
    if (address == null) {
        PlainRow(site.name, text = own) { ScoreBadge(site.ours) }
    } else {
        ActionRow(site.name, { onSite(address) }, text = own, icon = UiR.drawable.ic_globe) { ScoreBadge(site.ours) }
    }
}

@Composable
private fun Narration(one: ScoreDetails.Narration) = PlainRow(
    one.narrator,
    text = listOfNotNull(ratingsText(one.ratings), one.minutes?.let { lengthText(it) }, one.shop).joinToString(", "),
    icon = UiR.drawable.ic_headphones
) { ScoreBadge(one.score) }
