package org.bookduet.screen.settings

import androidx.compose.runtime.Composable
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.bookduet.library.Goals
import org.bookduet.library.PageColours
import org.bookduet.screen.settings.backup.BackupActions
import org.bookduet.screen.settings.backup.BackupNow
import org.bookduet.screen.settings.backup.BackupScreen
import org.bookduet.screen.settings.backup.Theirs
import org.bookduet.screen.settings.country.CountryNow
import org.bookduet.screen.settings.country.CountryScreen
import org.bookduet.screen.settings.country.ShopCountry
import org.bookduet.screen.settings.look.Appearance
import org.bookduet.screen.settings.look.LookScreen
import org.bookduet.screen.settings.notices.NoticeChoices
import org.bookduet.screen.settings.notices.NoticesNow
import org.bookduet.screen.settings.notices.NoticesScreen
import org.bookduet.screen.settings.privacy.PrivacyScreen
import org.bookduet.testing.checkPictures
import org.bookduet.ui.Accent
import org.bookduet.ui.Look
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencePicturesTest {

    @Test
    fun settings() = checkPictures("settings") {
        SettingsScreen(SettingsNow(Look.Dark, "Literata", 18, 1.0, true, 24, 0, "GB"), go = {}, onBack = {})
    }

    @Test
    fun look() = checkPictures("look") {
        LookScreen(
            Appearance.Shown(accent = Accent.Pine),
            PageColours.LikeApp,
            PageColours.Sepia,
            onLook = {},
            onTrueBlack = {},
            onAccent = {},
            onPage = { _, _ -> },
            onBack = {}
        )
    }

    @Test
    fun notices() = checkPictures("notices") {
        NoticesScreen(
            NoticesNow(
                setOf(Goals.Remind, NoticeChoices.NewByAuthors, NoticeChoices.Ready),
                remindAt = 21 * 60,
                allowed = false,
                server = true,
                followed = 0
            ),
            onChange = { _, _ -> },
            onTime = {},
            onAllow = {},
            onBack = {}
        )
    }

    @Test
    fun country() = checkPictures("country") {
        CountryScreen(
            CountryNow(
                Locale.UK,
                null,
                listOf(Locale.UK),
                "GB",
                null,
                listOf(
                    ShopCountry("litres-shop", "Litres", "RU", false, null),
                    ShopCountry("amazon-shop", "Amazon", "GB", true, "amazon.co.uk"),
                    ShopCountry("amazon-shop", "Audible", "GB", true, "audible.co.uk")
                )
            ),
            onLanguage = {},
            onCountry = {},
            go = {},
            onBack = {}
        )
    }

    @Test
    fun privacy() = checkPictures("privacy") {
        PrivacyScreen(
            crashReports = false,
            aiOutside = false,
            onCrashReports = {},
            onAiOutside = {},
            go = {},
            onBack = {}
        )
    }

    @Test
    fun backup() = checkPictures("backup") { Backup() }

    @Test
    fun `backup beside another phone's`() = checkPictures("backup_waits") { Backup(Theirs.Known) }

    @Composable
    private fun Backup(waitsFor: Theirs? = null) {
        val now = Instant.parse("2026-12-24T21:05:00Z")
        BackupScreen(
            BackupNow(
                onServer = true,
                server = true,
                last = Instant.parse("2026-12-24T03:10:00Z").toEpochMilli(),
                now = now,
                zone = ZoneId.of("Europe/London"),
                serverCopy = Instant.parse("2026-12-23T03:10:00Z").toEpochMilli(),
                waitsFor = waitsFor
            ),
            BackupActions({}, {}, {}, {}, {}, {}, {}),
            onBack = {}
        )
    }
}
