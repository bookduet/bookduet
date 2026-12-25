package org.bookduet.library

/**
 * The settings that more than one area of screens shows or follows. One that only its own area knows stays there. A
 * name that starts with [OnThisPhone] never goes into a copy for another phone.
 */
object Choices {
    const val OnThisPhone = "phone."

    val PageFont = choice("page.font", "Literata")
    val PageSize = choice("page.size", 18)

    /** The colours of a book's page while the app is dark, and while it is light. */
    val PageInDark = choice("page.dark", PageColours.LikeApp)
    val PageInLight = choice("page.light", PageColours.Sepia)

    val Speed = choice("listen.speed", 1.0)
    val WifiOnly = choice("downloads.wifi", true)

    /** Books to finish in a year. 0 for no goal. */
    val YearlyGoal = choice("goal.year", 24)

    /** A reminder in the evening of a day without reading, and when, in minutes since midnight. */
    val Remind = choice("remind", false)
    val RemindAt = choice("remind.at", 21 * 60)

    /**
     * Whether text may go to a voice or a language model that is neither on this phone nor on the reader's own server.
     * Ask before using one, such as a voice of Android's for which `Voice.isNetworkConnectionRequired` is true.
     */
    val AiOutside = choice("ai.outside", false)
}

enum class PageColours { LikeApp, White, Sepia, Grey, Dark, Black }
