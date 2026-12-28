package org.bookduet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.util.Locale
import kotlin.math.absoluteValue

/** A book's cover, or its title on a colour while there is no picture. A screen reader hears the title. */
@Composable
fun Cover(
    title: String,
    picture: Any?,
    modifier: Modifier = Modifier,
    width: Dp? = 72.dp,
    square: Boolean = false,
    audio: Boolean = false
) {
    var shown by remember(picture) { mutableStateOf(false) }
    val size = if (width == null) Modifier.fillMaxWidth() else Modifier.width(width)
    Box(
        modifier.then(size).aspectRatio(if (square) 1f else BookShape).clip(MaterialTheme.shapes.extraSmall)
            .background(colourOf(title)).clearAndSetSemantics { contentDescription = title }
    ) {
        if (!shown) {
            Text(
                title,
                Modifier.align(Alignment.Center).padding(4.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Serif,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (picture != null) {
            AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = {
                shown =
                    true
            })
        }
        if (audio) {
            Icon(
                painterResource(R.drawable.ic_headphones),
                null,
                Modifier.align(
                    Alignment.BottomEnd
                ).padding(4.dp).background(Color.White, CircleShape).padding(3.dp).size(14.dp),
                tint = Color(AudioBadge)
            )
        }
    }
}

/** Our score and, beside it, how many ratings are behind it. */
@Composable
fun ScoreBadge(stars: Double, modifier: Modifier = Modifier, ratings: String? = null) =
    ScoreBadge(scoreText(stars), modifier, ratings)

/** The same for stars that are already written, such as the reader's own. */
@Composable
fun ScoreBadge(stars: String, modifier: Modifier = Modifier, ratings: String? = null) {
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Row(
            Modifier.clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 6.dp, vertical = 1.dp),
            Arrangement.spacedBy(2.dp),
            Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_star),
                null,
                Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.tertiary
            )
            Text(
                stars,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
        }
        if (ratings != null) SoftText(ratings)
    }
}

/**
 * One line below the cover of a book: what readers think of it, and at the end how many they are or how far this reader
 * is, which goes to a second line where large text leaves no room. The line is there while nothing is known yet, so
 * that nothing moves when the rating comes.
 */
@Composable
fun UnderCover(score: Double?, isUnrated: Boolean, end: String? = null, isFinished: Boolean = false) = FlowRow(
    Modifier.fillMaxWidth(),
    Arrangement.SpaceBetween,
    itemVerticalAlignment = Alignment.CenterVertically
) {
    Box(Modifier.heightIn(min = with(LocalDensity.current) { LineHeight.toDp() }), Alignment.CenterStart) {
        if (score != null) {
            ScoreBadge(score)
        } else if (isUnrated) {
            CoverText(stringResource(R.string.not_rated), lines = 2)
        }
    }
    if (isFinished) {
        val finished = stringResource(R.string.finished)
        Icon(painterResource(R.drawable.ic_check), finished, Modifier.size(16.dp), MaterialTheme.colorScheme.primary)
    } else if (end != null) {
        CoverText(end)
    }
}

@Composable
private fun CoverText(text: String, lines: Int = 1) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelMedium,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis
)

/** "4.3", and "4" for a reader's own whole stars is left to the caller. */
fun scoreText(stars: Double): String = String.format(Locale.ROOT, "%.1f", stars)

/** 210, 9K, 1.6M: as short as the drawings have it. */
fun countText(count: Int): String = when {
    count < Thousand -> "$count"
    count < Million -> "${count / Thousand}K"
    else -> String.format(Locale.ROOT, "%.1fM", count / Million.toDouble()).replace(".0M", "M")
}

private fun colourOf(title: String) = Color(CoverColours[title.hashCode().absoluteValue % CoverColours.size])

private val LineHeight = 22.sp
const val BookShape = 0.66f
private const val Thousand = 1_000
private const val Million = 1_000_000
private const val AudioBadge = 0xFF17635D
private val CoverColours = listOf(
    0xFF7A2F2A,
    0xFF2A5A7A,
    0xFF5A4A2A,
    0xFF7A1F3A,
    0xFF5A551F,
    0xFF33335A,
    0xFF3A5A4A,
    0xFF6A4A7A
)
