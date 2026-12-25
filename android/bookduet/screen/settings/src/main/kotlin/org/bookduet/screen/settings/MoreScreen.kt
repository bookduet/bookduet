package org.bookduet.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.bookduet.nav.To
import org.bookduet.sources.R as SourcesR
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn

@Composable
fun MoreScreen(go: (To) -> Unit) {
    Column(Modifier.drawn("F1")) {
        TopBar(stringResource(R.string.more))
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars()) {
            GoRow(stringResource(R.string.sources), { go(To.Sources) }, icon = UiR.drawable.ic_library)
            GoRow(stringResource(SourcesR.string.downloads), { go(To.Downloads) }, icon = UiR.drawable.ic_download)
            GoRow(stringResource(R.string.listening), { go(To.Listening) }, icon = UiR.drawable.ic_headphones)
            GoRow(stringResource(R.string.about), { go(To.Help) }, icon = UiR.drawable.ic_info)
        }
    }
}
