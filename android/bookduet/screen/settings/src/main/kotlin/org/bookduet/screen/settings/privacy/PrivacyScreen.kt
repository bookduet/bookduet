package org.bookduet.screen.settings.privacy

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.bookduet.nav.To
import org.bookduet.screen.settings.R
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SwitchRow

@Composable
fun PrivacyScreen(
    crashReports: Boolean,
    aiOutside: Boolean,
    onCrashReports: (Boolean) -> Unit,
    onAiOutside: (Boolean) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) = Page("H7", stringResource(R.string.privacy), onBack) {
    item {
        Heading(stringResource(R.string.privacy_stays))
        Note(stringResource(R.string.privacy_stays_text))
    }
    item { Heading(stringResource(R.string.privacy_leaves)) }
    item {
        GoRow(
            stringResource(R.string.privacy_ratings),
            { go(To.RatingSources) },
            text = stringResource(R.string.privacy_ratings_text),
            icon = UiR.drawable.ic_star
        )
        GoRow(
            stringResource(R.string.privacy_free),
            { go(To.Shops) },
            text = stringResource(R.string.privacy_free_text),
            icon = UiR.drawable.ic_book
        )
        GoRow(
            stringResource(R.string.privacy_shops),
            { go(To.Shops) },
            text = stringResource(R.string.privacy_shops_text),
            icon = UiR.drawable.ic_shop
        )
        GoRow(
            stringResource(R.string.privacy_stars),
            { go(To.BringHistory) },
            text = stringResource(R.string.privacy_stars_text),
            icon = UiR.drawable.ic_import
        )
        GoRow(
            stringResource(R.string.privacy_dictionary),
            { go(To.Dictionaries) },
            text = stringResource(R.string.privacy_dictionary_text),
            icon = UiR.drawable.ic_globe
        )
    }
    item { Heading(stringResource(R.string.privacy_off)) }
    item {
        SwitchRow(
            stringResource(R.string.privacy_crashes),
            crashReports,
            onCrashReports,
            text = stringResource(R.string.privacy_crashes_text),
            icon = UiR.drawable.ic_alert
        )
        SwitchRow(
            stringResource(R.string.privacy_ai),
            aiOutside,
            onAiOutside,
            text = stringResource(R.string.privacy_ai_text),
            icon = UiR.drawable.ic_voice
        )
    }
}
