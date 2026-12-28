package org.bookduet.screen.settings

import android.icu.text.NumberFormat
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.library.Country
import org.bookduet.nav.To
import org.bookduet.screen.settings.look.title
import org.bookduet.ui.GoRow
import org.bookduet.ui.Look
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR

@Composable
fun SettingsScreen(now: SettingsNow, go: (To) -> Unit, onBack: () -> Unit) {
    val goal = if (now.yearlyGoal > 0) {
        pluralStringResource(R.plurals.settings_books, now.yearlyGoal, now.yearlyGoal)
    } else {
        stringResource(R.string.off)
    }
    val notifications = if (now.notifications > 0) {
        stringResource(R.string.settings_on, now.notifications)
    } else {
        stringResource(R.string.off)
    }
    val downloads = stringResource(if (now.wifiOnly) R.string.settings_wifi_only else R.string.settings_any_network)

    @Composable
    fun Row(title: Int, @DrawableRes icon: Int, to: To, value: String? = null) =
        GoRow(stringResource(title), { go(to) }, value = value, icon = icon)

    Page("H1", stringResource(R.string.settings), onBack) {
        item { Row(R.string.look, UiR.drawable.ic_moon, To.Look, stringResource(now.look.title)) }
        item { Row(R.string.settings_home, UiR.drawable.ic_home, To.ArrangeHome) }
        item {
            val page = stringResource(R.string.settings_font_size, now.font, now.fontSize)
            Row(R.string.settings_page, UiR.drawable.ic_text, To.PageSettings, page)
        }
        item {
            val speed = stringResource(R.string.settings_speed, speedText(now.speed))
            Row(R.string.settings_listening, UiR.drawable.ic_headphones, To.Listening, speed)
        }
        item { Row(R.string.settings_downloads, UiR.drawable.ic_download, To.Downloads, downloads) }
        item { Row(R.string.settings_goals, UiR.drawable.ic_clock, To.Goals, goal) }
        item { Row(R.string.notices, UiR.drawable.ic_alert, To.Notifications, notifications) }
        item { Row(R.string.country, UiR.drawable.ic_globe, To.Country, Country.shortNameOf(now.country)) }
        item { Row(R.string.privacy, UiR.drawable.ic_lock, To.Privacy) }
        item { Row(R.string.backup, UiR.drawable.ic_import, To.BackUp) }
    }
}

/** What is chosen now, said beside the row that leads to it. */
data class SettingsNow(
    val look: Look,
    val font: String,
    val fontSize: Int,
    val speed: Double,
    val wifiOnly: Boolean,
    val yearlyGoal: Int,
    /** How many kinds of notification can come. */
    val notifications: Int,
    val country: String
)

/** "1.0" and "1.25" */
private fun speedText(speed: Double): String = NumberFormat.getInstance().apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 2
}.format(speed)
