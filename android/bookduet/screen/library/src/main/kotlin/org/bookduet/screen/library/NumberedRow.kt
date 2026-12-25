package org.bookduet.screen.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.bookduet.library.Score
import org.bookduet.ui.Cover
import org.bookduet.ui.ScoreBadge
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.countText

/** A book in a list that counts: its number, its cover, and at the end what can be done with it. */
@Composable
internal fun NumberedRow(
    number: String?,
    title: String,
    onClick: () -> Unit,
    text: String? = null,
    score: Score? = null,
    cover: (@Composable () -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {}
) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp)
                .padding(horizontal = Side, vertical = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically
        ) {
            SoftText(number.orEmpty(), Modifier.widthIn(min = 20.dp))
            cover?.invoke()
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (text != null) SoftText(text)
                if (score != null) ScoreBadge(score.stars, ratings = countText(score.ratings))
            }
            end()
        }
        HorizontalDivider(Modifier.padding(horizontal = Side))
    }
}

@Composable
internal fun RowCover(title: String, picture: String?) = Cover(title, picture, width = 52.dp)
