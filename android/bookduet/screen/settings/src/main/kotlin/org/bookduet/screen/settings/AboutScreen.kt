package org.bookduet.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.ui.ListRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SoftText
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.linkOpener

private const val OurSource = "https://github.com/bookduet/bookduet"
private const val BookOrbitSource = "https://github.com/bookorbit/bookorbit"

/** The notices here are conditions of the licences of Lirelle and BookOrbit (ADDITIONAL_TERMS.md): keep them. */
@Composable
fun AboutScreen(version: String, onLicences: () -> Unit, onBack: () -> Unit) {
    val open = linkOpener()
    Column {
        TopBar(stringResource(R.string.about), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painterResource(UiR.drawable.ic_book),
                    null,
                    Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(stringResource(UiR.string.app_name), style = MaterialTheme.typography.headlineSmall)
                SoftText(stringResource(R.string.about_version, version))
            }
            ListRow(
                stringResource(R.string.about_source),
                text = stringResource(R.string.about_source_text),
                icon = UiR.drawable.ic_globe,
                onClick = { open(OurSource) },
            )
            ListRow(
                stringResource(R.string.about_licences),
                text = stringResource(R.string.about_licences_text),
                icon = UiR.drawable.ic_file,
                onClick = onLicences,
            )
            HorizontalDivider(Modifier.padding(20.dp, 12.dp))
            SoftText(stringResource(R.string.about_free), Modifier.padding(20.dp, 6.dp))
            SoftText(stringResource(R.string.about_lirelle), Modifier.padding(20.dp, 6.dp))
            ListRow(
                stringResource(R.string.about_bookorbit),
                text = stringResource(R.string.about_bookorbit_text),
                onClick = { open(BookOrbitSource) },
            )
        }
    }
}
