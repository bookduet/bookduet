package org.bookduet.screen.discover

import org.bookduet.server.BestAsked

/** As many ratings as one can call many. */
internal const val Many = 1_000

/** What a usual book gets from our server. */
private const val Usual = 4.0

/** Those nobody rated come last. When that is all of them, they stay as the libraries have them. */
internal fun List<Suggestion>.inOrder(order: BestAsked.Order): List<Suggestion> {
    val highest = compareByDescending<Suggestion> { it.score }.thenByDescending { it.ratings }
    return when {
        none { it.score != null } -> this
        order == BestAsked.Order.Gems -> filter { it.score != null && it.ratings < Many }.sortedWith(highest)
        order == BestAsked.Order.Highest -> sortedWith(highest)
        else -> sortedByDescending { it.loved() }
    }
}

/** Its score, had as many readers as one can call many found it usual besides. */
private fun Suggestion.loved(): Double? = score?.let { (it * ratings + Usual * Many) / (ratings + Many) }
