package org.bookduet.screen.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.To
import org.bookduet.ratings.Rating
import org.bookduet.ui.LinkText
import org.bookduet.ui.R as UiR
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText
import org.bookduet.ui.dayText
import org.bookduet.ui.ratingsText
import org.bookduet.ui.scoreText

@Composable
internal fun Go.ratingWays(book: BookRef, today: LocalDate): RatingWays {
    val isOnline by LocalOutside.current.online.collectAsStateWithLifecycle(true)
    return RatingWays(
        { to(To.Scores(book)) },
        { to(To.SignIn(it.kind, it.id)) },
        { to(To.RatingSources) },
        isOnline,
        today
    )
}

/** What readers think of a book, or why nobody can say. Nothing while [rating] isn't known: it comes in a moment. */
@Composable
internal fun RatingDoor(rating: Rating?, ways: RatingWays) {
    when (rating) {
        null -> Unit
        is Rating.Known -> {
            val all = ratingsText(rating.score.ratings)
            val from = rating.since?.let { dayText(it, ways.today) }
            val ratings = from?.let { stringResource(R.string.count_from, countText(rating.score.ratings), it) } ?: all
            val said = from?.let { stringResource(R.string.count_from, all, it) } ?: all
            Door(ways.onBehind, scoreText(rating.score.stars) + " " + said) {
                ScoreBadge(rating.score.stars, ratings = ratings)
            }
        }
        Rating.Looking -> Line(stringResource(R.string.looking_for_ratings))
        Rating.None -> Door(ways.onBehind) { SoftText(stringResource(R.string.no_ratings_yet)) }
        Rating.Silent -> if (ways.isOnline) {
            Door(ways.onBehind) { SoftText(stringResource(R.string.no_answer_about_ratings)) }
        } else {
            Line(stringResource(R.string.ratings_when_online))
        }
        is Rating.SignIn -> Door({ ways.onSignIn(rating.server) }) {
            SoftText(stringResource(R.string.sign_in_for_ratings), textAlign = TextAlign.Center)
        }
        Rating.Off -> FlowRow(
            horizontalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            SoftText(stringResource(R.string.ratings_are_off))
            LinkText(stringResource(R.string.turn_on), ways.onTurnOn)
        }
    }
}

/** As high as a door, so that what is below stays where it is when the answer comes. */
@Composable
private fun Line(text: String) =
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftText(text, textAlign = TextAlign.Center)
    }

@Composable
private fun Door(onClick: () -> Unit, said: String? = null, content: @Composable () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(percent = 50)).clickable(role = Role.Button, onClick = onClick)
        .semantics { if (said != null) contentDescription = said }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterVertically
) {
    Box(Modifier.weight(1f, fill = false)) { content() }
    Icon(painterResource(UiR.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}
