package org.bookduet.library

import java.time.DayOfWeek
import org.bookduet.store.DayTime
import org.bookduet.store.Spent

/** Days in a row: those until [now], and the most there ever were. Rest days aren't among them. */
data class Streak(val now: Int, val best: Int)

/** A day that counts, and which one in a row it is. */
data class DayInRow(val day: Long, val number: Int)

/**
 * The rules for days in a row and for the daily goal. Everything that shows either asks here.
 *
 * - A day counts from [countsFrom] minutes, read and heard together.
 * - Up to [restDays] days in each week may be missed. They don't count, and they don't end the row.
 * - Today isn't missed until it is over.
 * - No day is missed in less than 24 hours: who flies over the date line on Friday had no Saturday.
 */
data class Habit(val countsFrom: Int, val restDays: Int, val weekStart: DayOfWeek) {

    fun counts(day: Spent): Boolean = day.millis >= countsFrom * Minute

    /** Every one of [days] that counts, in order as they are given. */
    fun inRow(days: List<DayTime>): List<DayInRow> = Row().apply { days.forEach(::add) }.found

    /** At the moment [now], in milliseconds since 1970, on the reader's [today]. */
    fun streak(days: List<DayTime>, today: Long, now: Long): Streak {
        val row = Row().apply { days.forEach(::add) }
        val best = row.found.maxOfOrNull { it.number } ?: 0
        return Streak(if (row.goesOn(today, now)) row.found.last().number else 0, best)
    }

    private inner class Row {
        val found = mutableListOf<DayInRow>()
        private var last: DayTime? = null
        private var week = 0L
        private var rested = 0

        fun add(day: DayTime) {
            if (!counts(day)) return
            val goesOn = goesOn(day.day, day.firstAt)
            if (!goesOn) rested = 0
            found += DayInRow(day.day, if (goesOn) found.last().number + 1 else 1)
            last = day
        }

        /**
         * Whether the days between the last one and [next], at the moment [at], were rest days that are still allowed,
         * or none that the reader had.
         */
        fun goesOn(next: Long, at: Long): Boolean {
            val from = last ?: return false
            return at - from.lastAt < FullDay || (from.day + 1 until next).all(::rest)
        }

        private fun rest(day: Long): Boolean {
            // 1 January 1970, day 0, was a Thursday.
            val now = Math.floorDiv(day + DayOfWeek.THURSDAY.value - weekStart.value, DaysInWeek)
            if (now != week) rested = 0
            week = now
            rested++
            return rested <= restDays
        }
    }

    companion object {
        /** Whether [day] reached a daily goal of [minutes]. */
        fun met(day: Spent, minutes: Int): Boolean = minutes > 0 && day.millis >= minutes * Minute

        /** The reader's day: [clock]'s, or the next if they read in it before flying back over the date line. */
        fun today(clock: Long, lastRead: Long?): Long = if (lastRead == clock + 1) lastRead else clock

        private const val Minute = 60_000L
        private const val FullDay = 24 * 60 * Minute
        private const val DaysInWeek = 7L
    }
}
