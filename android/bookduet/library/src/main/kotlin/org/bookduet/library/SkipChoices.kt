package org.bookduet.library

/** How far the player's two buttons skip, in seconds. */
object SkipChoices {
    val all = listOf(5, 10, 15, 30)
    val back = choice("listening.back", 15)
    val forward = choice("listening.forward", 30)
}
