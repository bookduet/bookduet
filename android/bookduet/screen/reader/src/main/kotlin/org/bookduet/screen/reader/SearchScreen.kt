package org.bookduet.screen.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Finding
import org.bookduet.screen.reader.book.at
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.SearchField
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** E11 */
@Composable
internal fun SearchScreen(
    now: BookNow,
    found: Finding,
    onSearch: (String) -> Unit,
    onHit: (Finding.Hit) -> Unit,
    onBack: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (found.text.isEmpty()) focus.requestFocus() }
    Page("E11", stringResource(R.string.search_in_book), onBack) {
        item {
            SearchField(
                found.text,
                stringResource(R.string.search_hint),
                onSearch,
                Modifier.padding(horizontal = Side).focusRequester(focus)
            )
        }
        item {
            when {
                found.total != null -> Note(pluralStringResource(R.plurals.places, found.total, found.total))
                found.text.trim().length > 1 -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(Side))
            }
        }
        items(found.hits.size) { index ->
            HitRow(found.hits[index], now) { onHit(found.hits[index]) }
        }
    }
}

@Composable
private fun HitRow(hit: Finding.Hit, now: BookNow, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp)
            .padding(horizontal = Side, vertical = 10.dp),
        Arrangement.spacedBy(2.dp)
    ) {
        Text(
            buildAnnotatedString {
                append(hit.before)
                withStyle(
                    SpanStyle(MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                ) { append(hit.found) }
                append(hit.after)
            }
        )
        val page = hit.at?.let { at -> now.length?.page(at) }?.let { stringResource(R.string.in_chapter_page, it) }
        SoftText(listOfNotNull(hit.at?.let(now.chapters::at)?.title, page).joinToString(", "))
    }
    HorizontalDivider(Modifier.padding(horizontal = Side), color = MaterialTheme.colorScheme.outlineVariant)
}
