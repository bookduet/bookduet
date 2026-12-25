package org.bookduet.library

/**
 * The settings that more than one area of screens shows or follows and that have no group of their own, as [Goals] do.
 * One that only its own area knows stays there. A name that starts with [OnThisPhone] never goes into a copy for
 * another phone.
 */
object Choices {
    const val OnThisPhone = "phone."

    /** A font by its id; [FontNames] says what the reader calls it. */
    val PageFont = choice("page.font", "literata")
    val PageSize = choice("page.size", 18)

    /** The colours of a book's page while the app is dark, and while it is light. */
    val PageInDark = choice("page.dark", PageColours.LikeApp)
    val PageInLight = choice("page.light", PageColours.Sepia)

    /**
     * Whether text may go to a voice or a language model that is neither on this phone nor on the reader's own server.
     * Ask before using one, such as a voice of Android's for which `Voice.isNetworkConnectionRequired` is true.
     */
    val AiOutside = choice("ai.outside", false)
}

enum class PageColours { LikeApp, White, Sepia, Dark, Black }

/** What the reader calls a font, by the id it is chosen by. */
fun interface FontNames {
    fun nameOf(font: String): String
}
