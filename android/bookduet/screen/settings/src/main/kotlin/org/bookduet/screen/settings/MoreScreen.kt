package org.bookduet.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.bookduet.ui.GoRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars
import org.bookduet.ui.drawn

@Composable
fun MoreScreen(onAbout: () -> Unit, onTaste: () -> Unit) {
    Column(Modifier.drawn("F1")) {
        TopBar(stringResource(R.string.more))
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars()) {
            GoRow(stringResource(R.string.your_taste), onTaste, icon = UiR.drawable.ic_star)
            GoRow(stringResource(R.string.about), onAbout, icon = UiR.drawable.ic_info)
        }
    }
}
