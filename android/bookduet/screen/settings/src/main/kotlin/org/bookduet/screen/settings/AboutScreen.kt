package org.bookduet.screen.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import java.net.URLEncoder
import org.bookduet.nav.To
import org.bookduet.ui.GoRow
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SoftText

internal const val OurSource = "https://github.com/bookduet/bookduet"
private const val BookOrbitSource = "https://github.com/bookorbit/bookorbit"

/** The notices here are conditions of the licences of Lirelle and BookOrbit (ADDITIONAL_TERMS.md): keep them. */
@Composable
fun AboutScreen(version: String, open: (String) -> Unit, go: (To) -> Unit, onBack: () -> Unit) {
    Page("F12", stringResource(R.string.about), onBack) {
        item { AppName(version) }
        item {
            GoRow(stringResource(R.string.about_how), {
                open("$OurSource/blob/main/docs/bookduet/GUIDE.md")
            }, text = stringResource(R.string.about_how_text), icon = UiR.drawable.ic_info)
            GoRow(stringResource(R.string.about_report), {
                open("$OurSource/issues/new?body=${reportOf(version)}")
            }, text = stringResource(R.string.about_report_text), icon = UiR.drawable.ic_alert)
            GoRow(stringResource(R.string.about_source), {
                open(OurSource)
            }, text = stringResource(R.string.about_source_text), icon = UiR.drawable.ic_globe)
            GoRow(stringResource(R.string.about_licences), {
                go(To.Licences)
            }, text = stringResource(R.string.about_licences_text), icon = UiR.drawable.ic_file)
            GoRow(stringResource(R.string.about_privacy), { go(To.Privacy) }, icon = UiR.drawable.ic_lock)
        }
        item {
            Note(stringResource(R.string.about_both))
            HorizontalDivider(Modifier.padding(20.dp, 12.dp))
            Note(stringResource(R.string.about_free))
            Note(stringResource(R.string.about_lirelle))
            GoRow(stringResource(R.string.about_bookorbit), {
                open(BookOrbitSource)
            }, text = stringResource(R.string.about_bookorbit_text))
        }
    }
}

@Composable
private fun AppName(version: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painterResource(UiR.drawable.ic_book),
            null,
            Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(stringResource(UiR.string.app_name), style = MaterialTheme.typography.headlineSmall)
        SoftText(stringResource(R.string.about_version, version))
    }
}

/** What a report starts with. The reader sees it on GitHub before sending anything. */
internal fun reportOf(version: String): String =
    URLEncoder.encode("BookDuet $version, Android ${Build.VERSION.RELEASE}\n\n", "UTF-8")
