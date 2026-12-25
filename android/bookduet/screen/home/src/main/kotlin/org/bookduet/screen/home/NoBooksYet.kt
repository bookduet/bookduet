package org.bookduet.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.nav.DiscoverPart
import org.bookduet.nav.To
import org.bookduet.ui.MainButton
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SearchDoor
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.drawn

/** Home before the first book. */
@Composable
fun NoBooksYet(go: (To) -> Unit) {
    Column(Modifier.fillMaxSize().drawn("A3").safeDrawingPadding().padding(horizontal = Side)) {
        SearchDoor(stringResource(R.string.search_everything), { go(To.Search()) }, Modifier.padding(vertical = 12.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally
        ) {
            Icon(
                painterResource(UiR.drawable.ic_book),
                null,
                Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                stringResource(R.string.no_books),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            SoftText(stringResource(R.string.no_books_text), Modifier.padding(bottom = 12.dp), TextAlign.Center)
            Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.choose_folder), { go(To.PhoneFolders) })
                SoftButton(stringResource(R.string.connect_server), { go(To.AddSource) })
                SoftButton(stringResource(R.string.find_free), { go(To.Discover(DiscoverPart.Free)) })
            }
        }
    }
}
