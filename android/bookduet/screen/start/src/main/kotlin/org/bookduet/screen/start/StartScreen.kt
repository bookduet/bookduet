package org.bookduet.screen.start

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
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.drawn

/** On an unfolded phone, rows and buttons as wide as the screen would be hard to take in. */
internal val MostWide = 480.dp

/** Shown once, at the very first start. Nothing on it has to be done, and all of it can be done later. */
@Composable
fun StartScreen(go: (To) -> Unit) {
    Column(
        Modifier.fillMaxSize().drawn("A1").safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.weight(1f).widthIn(max = MostWide).verticalScroll(rememberScrollState()),
            Arrangement.Center
        ) {
            Column(
                Modifier.fillMaxWidth().padding(Side, 32.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterHorizontally
            ) {
                Icon(
                    painterResource(UiR.drawable.ic_book),
                    null,
                    Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    stringResource(UiR.string.app_name),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall
                )
                SoftText(stringResource(R.string.start_about), textAlign = TextAlign.Center)
            }
            GoRow(
                stringResource(R.string.start_phone),
                { go(To.PhoneFolders) },
                text = stringResource(R.string.start_phone_text),
                icon = UiR.drawable.ic_phone
            )
            GoRow(
                stringResource(R.string.start_server),
                { go(To.AddSource) },
                text = stringResource(R.string.start_server_text),
                icon = UiR.drawable.ic_library
            )
            GoRow(
                stringResource(R.string.start_free),
                { go(To.Discover(DiscoverPart.Free)) },
                text = stringResource(R.string.start_free_text),
                icon = UiR.drawable.ic_discover
            )
        }
        Column(
            Modifier.widthIn(max = MostWide).padding(Side, 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterHorizontally
        ) {
            SoftButton(stringResource(R.string.start_look), { go(To.Home) })
            SoftText(stringResource(R.string.start_no_account), textAlign = TextAlign.Center)
        }
    }
}
