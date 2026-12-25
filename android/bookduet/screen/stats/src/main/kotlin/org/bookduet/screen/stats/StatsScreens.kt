package org.bookduet.screen.stats

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.Choice
import org.bookduet.library.Goals
import org.bookduet.library.Progress
import org.bookduet.library.Settings
import org.bookduet.library.Undo
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Outside
import org.bookduet.nav.Period
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.Messages
import org.bookduet.ui.R as UiR

@ContributesIntoSet(AppScope::class)
@Inject
@Suppress("LongParameterList", "TooManyFunctions") // What each of its screens shows, and one function for each.
class StatsScreens(
    private val stats: ReadingStats,
    private val finished: FinishedBooks,
    private val notes: Notes,
    private val settings: Settings,
    private val progress: Progress,
    private val clock: Clock,
    /** What the reader changes is written, also when they leave the screen at once. */
    private val scope: CoroutineScope
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Stats> { place -> TheStats(place.period, go) }
        entry<To.Goals> { TheGoals(go) }
        entry<To.FinishedBooks> { TheFinished(go) }
        entry<To.TimeByBook> { place -> TheBookTime(place.work, go) }
        entry<To.Awards> { TheAwards(go) }
        entry<To.AllNotes> { TheNotes(go) }
        entry<To.ShareNotes> { place -> ShareNotes(place.work, go) }
    }

    @Composable
    private fun TheStats(first: Period, go: Go) {
        var open by rememberSaveable { mutableStateOf(first) }
        // The other stretches are tabs of this screen, not places to go back from.
        val lead = { place: To -> if (place is To.Stats) open = place.period else go.to(place) }
        StatsScreen(open, { open = it }, go::back) {
            when (open) {
                Period.Week -> stats.week.now()?.let { WeekPart(it, lead) }
                Period.Month -> TheMonth(lead)
                Period.Year -> stats.year.now()?.let { YearPart(it, lead) }
                Period.All -> stats.all.now()?.let { AllPart(it, lead) }
            }
        }
    }

    @Composable
    private fun TheMonth(go: (To) -> Unit) {
        val month = stats.month.now() ?: return
        var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
        // A day of last month is no longer on the screen after midnight.
        val day = chosen?.let(LocalDate::ofEpochDay)?.takeIf { it.month == month.today.month } ?: month.today
        val books = remember(day) { stats.on(day) }.now()
        MonthPart(month, day, books, { chosen = it.toEpochDay() }, go)
    }

    @Composable
    private fun TheGoals(go: Go) {
        val now = remember { goals() }.now() ?: return
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val refused = stringResource(R.string.notice_refused)
        val change = remember(outside) {
            object : GoalChanges {
                override fun yearly(books: Int) = set(Goals.Yearly, books)

                override fun daily(minutes: Int) = set(Goals.Daily, minutes)

                override fun streak(on: Boolean) = set(Goals.Streak, on)

                override fun dayFrom(minutes: Int) = set(Goals.DayFrom, minutes)

                override fun restDays(days: Int) = set(Goals.RestDays, days)

                override fun remind(on: Boolean) = tell(Goals.Remind, on, outside, messages, refused)

                override fun remindAt(minutes: Int) {
                    set(Goals.RemindAt, minutes)
                    remind(true)
                }

                override fun clear() {
                    scope.launch { progress.clear() }
                }
            }
        }
        GoalsScreen(now, change, go::back)
    }

    @Composable
    private fun TheFinished(go: Go) {
        val messages = LocalMessages.current
        val undo = stringResource(UiR.string.undo)
        val moved = stringResource(R.string.finished_moved)
        val forgotten = stringResource(R.string.finished_forgotten)
        fun change(said: String, what: suspend () -> Undo) {
            scope.launch {
                val undoing = what()
                messages.undoable(said, undo) { undoing.undo() }
            }
        }
        FinishedScreen(
            finished.all.now(),
            LocalDate.now(clock),
            go::to,
            onMove = { book, day -> change(moved) { finished.move(book.work, day) } },
            onForget = { book -> change(forgotten) { finished.forget(book.work) } },
            onBack = go::back
        )
    }

    @Composable
    private fun TheBookTime(first: Long?, go: Go) {
        var chosen by rememberSaveable { mutableStateOf(first) }
        val last = stats.lastRead.now()
        val work = chosen ?: last
        val book = work?.let { remember(it) { stats.book(it) }.now() }
        val month = stats.booksThisMonth.now().orEmpty()
        BookTimeScreen(book, month, { chosen = it }, go::back)
    }

    @Composable
    private fun TheAwards(go: Go) {
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val refused = stringResource(R.string.notice_refused)
        val tells = remember { settings.of(TellAwards) }.now() == true
        AwardsScreen(
            stats.awards.now(),
            tells,
            { tell(TellAwards, it, outside, messages, refused) },
            go::to,
            go::back
        )
    }

    @Composable
    private fun TheNotes(go: Go) {
        var search by rememberSaveable { mutableStateOf("") }
        val words = remember { MutableStateFlow(search) }
        val found = remember { notes.found(words) }.now()
        NotesScreen(found, search, LocalDate.now(clock), {
            search = it
            words.value = it
        }, go::to, go::back)
    }

    @Composable
    private fun ShareNotes(work: Long?, go: Go) {
        val all = notes.all.now() ?: return
        val outside = LocalOutside.current
        val resources = LocalResources.current
        val messages = LocalMessages.current
        val nowhere = stringResource(R.string.notes_nowhere)
        val saved = stringResource(R.string.notes_saved)
        val full = stringResource(R.string.notes_not_written)
        fun write(some: List<NoteOn>, format: NotesFormat, give: suspend (String, ByteArray) -> Unit) {
            go.back()
            // Android's own screens are opened from the main thread.
            scope.launch(Dispatchers.Main) {
                val bytes = withContext(Dispatchers.Default) { format.write(resources.linesOf(some)).toByteArray() }
                try {
                    give(format.fileName(resources.nameOf(some)), bytes)
                } catch (_: IOException) {
                    messages.say(full)
                }
            }
        }
        ShareNotesSheet(
            all,
            work,
            onShare = { format, some ->
                write(some, format) { name, bytes ->
                    if (!outside.share(name, format.type, bytes)) messages.say(nowhere)
                }
            },
            onSave = { format, some ->
                write(some, format) { name, bytes ->
                    if (outside.save(name, format.type, bytes)) messages.say(saved)
                }
            }
        )
    }

    private fun goals(): Flow<GoalsNow> = combine(
        combine(settings.of(Goals.Yearly), settings.of(Goals.Daily), settings.of(Goals.Streak), ::Triple),
        combine(settings.of(Goals.DayFrom), settings.of(Goals.RestDays), ::Pair),
        combine(settings.of(Goals.Remind), settings.of(Goals.RemindAt), ::Pair)
    ) { (yearly, daily, streak), (dayFrom, restDays), (remind, remindAt) ->
        GoalsNow(yearly, daily, streak, dayFrom, restDays, remind, remindAt)
    }

    private fun <T> set(choice: Choice<T>, value: T) {
        scope.launch { settings.set(choice, value) }
    }

    /** Turns on something that needs Android's permission to notify, if the reader gives it. */
    private fun tell(choice: Choice<Boolean>, on: Boolean, outside: Outside, messages: Messages, refused: String) {
        scope.launch(Dispatchers.Main) {
            if (!on || outside.allow(Manifest.permission.POST_NOTIFICATIONS)) {
                settings.set(choice, on)
            } else {
                messages.say(refused)
            }
        }
    }
}

/** What a flow says now; null until it has said anything. */
@Composable
private fun <T : Any> Flow<T?>.now(): T? = collectAsStateWithLifecycle(null).value
