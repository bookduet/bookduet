package org.bookduet.suggestions

import kotlinx.coroutines.flow.map

/** What one shop sells most, with the places it gave them: a book that is left out leaves a gap. */
data class ShopsBest(
    val id: String,
    val name: String,
    val at: Long?,
    val books: List<IndexedValue<Suggestion>>,
    /** Those that nobody has rated yet, where the others are sorted by what readers think. */
    val unrated: List<Suggestion> = emptyList()
) {
    val isEmpty: Boolean get() = books.isEmpty() && unrated.isEmpty()

    /** Those that many people love first. */
    fun lovedFirst(): ShopsBest {
        val (rated, unrated) = books.map { it.value }.partition { it.worth != null }
        return copy(books = rated.sortedByDescending { it.worth }.withIndex().toList(), unrated = unrated)
    }
}
