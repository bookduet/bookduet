package org.bookduet.screen.discover

import org.bookduet.server.BestAsked
import org.bookduet.store.Proven
import org.bookduet.suggestions.Suggestion

/** As many ratings as one can call many. */
internal const val Many = 1_000

/** Those nobody rated come last. When that is all of them, they stay as the libraries have them. */
internal fun List<Suggestion>.inOrder(order: BestAsked.Order): List<Suggestion> {
    return when {
        none { it.score != null } -> this
        order == BestAsked.Order.Gems ->
            filter { it.score != null && it.ratings < Many }.sortedByDescending { it.worth }
        order == BestAsked.Order.Highest -> filter { it.score != null && it.ratings >= Proven }
            .sortedWith(compareByDescending<Suggestion> { it.score }.thenByDescending { it.ratings })
        else -> sortedByDescending { it.worth }
    }
}
