package org.bookduet.suggestions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.bookduet.ui.Card
import org.bookduet.ui.Cover
import org.bookduet.ui.MainButton
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

/** One book for who doesn't want to choose, and another when it isn't the right one. */
@Composable
fun PickOne(
    books: List<Suggestion>,
    likedBy: Map<String, Int>,
    onOpen: (Suggestion) -> Unit,
    onRead: (Suggestion) -> Unit
) {
    var turn by rememberSaveable { mutableIntStateOf(0) }
    val one = books[turn % books.size]
    Card(Modifier.padding(horizontal = Side, vertical = 4.dp)) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.clickable(role = Role.Button) { onOpen(one) },
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically
            ) {
                Cover(one.book.title, one.cover, width = 72.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Text(one.book.title, style = MaterialTheme.typography.titleMedium)
                    Rating(one)
                    SoftText(reasonFor(one, likedBy) ?: stringResource(R.string.why_unread))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val hears = one.yours?.hasText == false
                MainButton(
                    stringResource(if (hears) R.string.listen else R.string.read),
                    { onRead(one) },
                    Modifier.weight(1f)
                )
                if (books.size > 1) {
                    SoftButton(stringResource(R.string.another), { turn++ }, Modifier.weight(1f))
                }
            }
        }
    }
}
