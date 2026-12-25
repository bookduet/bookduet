package org.bookduet.screen.settings

import android.Manifest
import android.provider.Settings as AndroidSettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.Country
import org.bookduet.library.DownloadChoices
import org.bookduet.library.Following
import org.bookduet.library.FontNames
import org.bookduet.library.Goals
import org.bookduet.library.ListenChoices
import org.bookduet.library.Settings
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.screen.settings.backup.BackupActions
import org.bookduet.screen.settings.backup.BackupNow
import org.bookduet.screen.settings.backup.BackupScreen
import org.bookduet.screen.settings.backup.Backups
import org.bookduet.screen.settings.backup.Chosen
import org.bookduet.screen.settings.backup.CopyProblem
import org.bookduet.screen.settings.backup.Sent
import org.bookduet.screen.settings.backup.ServersCopy
import org.bookduet.screen.settings.backup.Theirs
import org.bookduet.screen.settings.country.CountryNow
import org.bookduet.screen.settings.country.CountryScreen
import org.bookduet.screen.settings.country.Languages
import org.bookduet.screen.settings.country.ShopCountries
import org.bookduet.screen.settings.look.Appearance
import org.bookduet.screen.settings.look.LookScreen
import org.bookduet.screen.settings.notices.EveryNotice
import org.bookduet.screen.settings.notices.Notices
import org.bookduet.screen.settings.notices.NoticesNow
import org.bookduet.screen.settings.notices.NoticesScreen
import org.bookduet.screen.settings.privacy.Crashes
import org.bookduet.screen.settings.privacy.PrivacyScreen
import org.bookduet.server.Advice
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** H1 and what it leads to of this area. The page, listening and the rest are their own areas'. */
@ContributesIntoSet(AppScope::class)
@Inject
@Suppress("LongParameterList") // One for each thing that is set here.
class PreferenceScreens(
    private val settings: Settings,
    private val appearance: Appearance,
    private val fonts: FontNames,
    private val notices: Notices,
    private val following: Following,
    private val advice: Advice,
    private val country: Country,
    private val shops: ShopCountries,
    private val languages: Languages,
    private val backups: Backups,
    private val clock: Clock,
    /** For what is chosen on a screen that is left at once. */
    private val scope: CoroutineScope
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Settings> {
            val allowed by notifying()
            val now by remember { settingsNow() }.collectAsStateWithLifecycle(null)
            now?.let { SettingsScreen(if (allowed) it else it.copy(notifications = 0), go::to, go::back) }
        }
        entry<To.Look> { Look(go) }
        entry<To.Notifications> { Notifications(go) }
        entry<To.Country> { Countries(go) }
        entry<To.Privacy> {
            val crashes by settings.of(Crashes.Wanted).collectAsStateWithLifecycle(null)
            val outside by settings.of(Choices.AiOutside).collectAsStateWithLifecycle(null)
            PrivacyScreen(
                crashes ?: return@entry,
                outside ?: return@entry,
                { set(Crashes.Wanted, it) },
                { set(Choices.AiOutside, it) },
                go::to,
                go::back
            )
        }
        entry<To.BackUp> { BackUp(go) }
    }

    private fun <T> set(choice: Choice<T>, value: T) {
        scope.launch { settings.set(choice, value) }
    }

    private fun wanted(): Flow<Set<Choice<Boolean>>> =
        combine(EveryNotice.map { kind -> settings.of(kind).map { on -> kind.takeIf { on } } }) {
            it.filterNotNull().toSet()
        }

    private fun settingsNow(): Flow<SettingsNow> = combine(
        combine(appearance.now, country.now, wanted(), ::Triple),
        settings.of(Choices.PageFont),
        settings.of(Choices.PageSize),
        combine(settings.of(ListenChoices.Speed), settings.of(DownloadChoices.wifiOnly), ::Pair),
        settings.of(Goals.Yearly)
    ) { (look, country, notices), font, size, (speed, wifi), goal ->
        SettingsNow(look.look, fonts.nameOf(font), size, speed, wifi, goal, notices.size, country)
    }

    /** Whether Android lets the app notify; looked at anew when the reader comes back from Android's own settings. */
    @Composable
    private fun notifying() = remember { mutableStateOf(notices.allowed()) }.also { allowed ->
        LifecycleResumeEffect(Unit) {
            allowed.value = notices.allowed()
            onPauseOrDispose {}
        }
    }

    @Composable
    private fun Look(go: Go) {
        val shown by appearance.now.collectAsStateWithLifecycle(null)
        val inDark by settings.of(Choices.PageInDark).collectAsStateWithLifecycle(null)
        val inLight by settings.of(Choices.PageInLight).collectAsStateWithLifecycle(null)
        LookScreen(
            shown ?: return,
            inDark ?: return,
            inLight ?: return,
            onLook = { set(Appearance.Looks, it) },
            onTrueBlack = { set(Appearance.TrueBlack, it) },
            onAccent = { set(Appearance.Accents, it) },
            onPage = { dark, colours -> set(if (dark) Choices.PageInDark else Choices.PageInLight, colours) },
            onBack = go::back
        )
    }

    @Composable
    private fun Notifications(go: Go) {
        val messages = LocalMessages.current
        val outside = LocalOutside.current
        val resources = LocalResources.current
        val asking = rememberCoroutineScope()
        var allowed by notifying()
        val on by remember { wanted() }.collectAsStateWithLifecycle(null)
        val at by settings.of(Goals.RemindAt).collectAsStateWithLifecycle(Goals.RemindAt.atFirst)
        val server by advice.there.collectAsStateWithLifecycle(false)
        val followed by following.authors.collectAsStateWithLifecycle(emptyList())

        /** Android asks once or twice. After that only its own settings can change it. */
        fun allow(then: () -> Unit = {}) = asking.launch {
            allowed = notices.allowed() || outside.allow(Manifest.permission.POST_NOTIFICATIONS)
            if (allowed) return@launch then()
            messages.offer(
                resources.getString(R.string.notices_refused),
                resources.getString(R.string.notices_phone_settings)
            ) { outside.phoneSettings(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS) }
        }

        NoticesScreen(
            NoticesNow(on ?: return, at, allowed, server, followed.size),
            onChange = { kind, wanted -> if (wanted) allow { set(kind, true) } else set(kind, false) },
            onTime = { set(Goals.RemindAt, it) },
            onAllow = { allow() },
            onBack = go::back
        )
    }

    @Composable
    private fun Countries(go: Go) {
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val chosen by remember { country.chosen.map { Known(it) } }.collectAsStateWithLifecycle(null)
        val rows by shops.all.collectAsStateWithLifecycle(emptyList())
        val before = chosen ?: return
        CountryScreen(
            CountryNow(
                languages.now(),
                languages.chosen(),
                languages.all(),
                country.ofPhone(),
                before.country,
                rows
            ),
            onLanguage = languages::choose,
            onCountry = { new ->
                scope.launch {
                    country.choose(new)
                    val name = Country.nameOf(new ?: country.ofPhone())
                    messages.undoable(
                        resources.getString(R.string.country_changed, name),
                        resources.getString(UiR.string.undo)
                    ) { country.choose(before.country) }
                }
            },
            go = go::to,
            onBack = go::back
        )
    }

    /** What was chosen, once it is known: that nothing was is something else. */
    private class Known(val country: String?)

    @Composable
    private fun BackUp(go: Go) {
        val messages = LocalMessages.current
        val outside = LocalOutside.current
        val resources = LocalResources.current
        var chosen by remember { mutableStateOf<Chosen?>(null) }
        var busy by remember { mutableStateOf(false) }
        val onServer by settings.of(Backups.OnServer).collectAsStateWithLifecycle(null)
        val last by backups.last.collectAsStateWithLifecycle(null)
        val server by advice.there.collectAsStateWithLifecycle(false)
        val there by produceState<ServersCopy?>(null, last) { value = backups.onServer() }
        val ours by backups.ours.collectAsStateWithLifecycle(null)

        fun during(what: suspend () -> Unit) = scope.launch {
            busy = true
            try {
                what()
            } catch (problem: CopyProblem) {
                messages.say(resources.getString(problem.said()))
            } finally {
                busy = false
            }
        }
        BackupScreen(
            BackupNow(
                onServer ?: return,
                server,
                last ?: return,
                clock.instant(),
                clock.zone,
                there?.chosen?.seen?.madeAt,
                chosen?.seen,
                busy,
                there?.takeIf { copy -> ours?.let { copy.at !in it } ?: false }
                    ?.let { if (it.tooNew) Theirs.TooNew else Theirs.Known }
            ),
            BackupActions(
                onServer = { set(Backups.OnServer, it) },
                onSave = {
                    during { if (backups.saveTo(outside)) messages.say(resources.getString(R.string.backup_saved)) }
                },
                onChoose = { during { chosen = backups.choose(outside) } },
                onChooseServer = { chosen = there?.chosen },
                onReplace = {
                    during {
                        val sent = backups.keepOnServer(replacing = true)
                        val said = if (sent == Sent.Done) R.string.backup_saved else R.string.backup_not_sent
                        messages.say(resources.getString(said))
                    }
                },
                onSure = {
                    chosen?.let {
                        during {
                            backups.bringBack(it)
                            messages.say(resources.getString(R.string.backup_restored))
                        }
                    }
                },
                onNotSure = { chosen = null }
            ),
            onBack = go::back
        )
    }

    private fun CopyProblem.said() = when (this) {
        is CopyProblem.Damaged -> R.string.backup_damaged
        is CopyProblem.TooNew -> R.string.backup_too_new
        is CopyProblem.NotRead -> R.string.backup_not_read
        is CopyProblem.NotSaved -> R.string.backup_not_saved
    }
}
