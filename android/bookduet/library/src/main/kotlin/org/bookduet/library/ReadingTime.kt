package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.bookduet.store.DayTime
import org.bookduet.store.Stats
import org.bookduet.store.TimeSpent

/** The time spent reading, as more than one area shows it. */
@OptIn(ExperimentalCoroutinesApi::class)
@SingleIn(AppScope::class)
@Inject
class ReadingTime(private val stats: Stats, private val settings: Settings, private val clock: Clock) {

    /** The reader's day, also when midnight comes while a screen is open. */
    val today: Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now(clock).toEpochDay())
            delay(Tick)
        }
    }.distinctUntilChanged().flatMapLatest { day ->
        stats.days(day + 1, day + 1).map { ahead -> Habit.today(day, ahead.firstOrNull()?.day) }
    }.distinctUntilChanged().map(LocalDate::ofEpochDay)

    val habit: Flow<Habit> = combine(settings.of(Goals.DayFrom), settings.of(Goals.RestDays)) { from, rest ->
        Habit(from, rest, WeekFields.of(Locale.getDefault()).firstDayOfWeek)
    }

    /** Null when the reader doesn't want to see it. */
    val streak: Flow<Streak?> = settings.of(Goals.Streak).flatMapLatest { shown ->
        if (!shown) flowOf(null) else combine(stats.days(), today, habit) { days, today, habit ->
            habit.streak(days, today.toEpochDay(), clock.millis())
        }
    }.flowOn(Dispatchers.Default)

    /** The last [count] days, today included. Those without reading are left out. */
    fun lastDays(count: Int): Flow<List<DayTime>> = today.flatMapLatest { stats.days(it.toEpochDay() - count + 1) }

    val lastWeek: Flow<TimeSpent> =
        lastDays(DaysInWeek).map { days -> TimeSpent(days.sumOf { it.read }, days.sumOf { it.heard }) }

    /** How many books were finished in the year of [today]. */
    val finishedThisYear: Flow<Int> = today.map { it.year }.distinctUntilChanged().flatMapLatest { year ->
        stats.finishedCount(LocalDate.of(year, 1, 1).toEpochDay(), LocalDate.of(year, 12, 31).toEpochDay())
    }

    /** The first moment of [year] on the reader's clock, in milliseconds since 1970. */
    fun startOf(year: Int): Long = LocalDate.of(year, 1, 1).atStartOfDay(clock.zone).toInstant().toEpochMilli()

    private companion object {
        const val Tick = 60_000L
        const val DaysInWeek = 7
    }
}

/** How far the reader's clock is ahead of UTC at [millis], in milliseconds. */
fun Clock.offsetAt(millis: Long): Int = zone.rules.getOffset(Instant.ofEpochMilli(millis)).totalSeconds * SecondMillis

private const val SecondMillis = 1_000
