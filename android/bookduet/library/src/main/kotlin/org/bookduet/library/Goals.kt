package org.bookduet.library

/** What the reader chose in Goals and streak. */
object Goals {
    /** Books a year. 0 is off. */
    val Yearly = choice("yearlyGoal", 24)

    /** Minutes a day. 0 is off. */
    val Daily = choice("dailyGoal", 0)

    /** When this is off, no screen says anything about days in a row. */
    val Streak = choice("streak", true)

    /** From how many minutes a day counts. */
    val DayFrom = choice("dayCountsFrom", 5)

    /** How many days of a week may be missed. */
    val RestDays = choice("restDays", 2)

    val Remind = choice("readingReminder", false)

    /** When to remind, in minutes after midnight. */
    val RemindAt = choice("readingReminderAt", 21 * 60, among = 0..<24 * 60)
}
