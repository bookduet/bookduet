package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import org.bookduet.store.BroadGenres
import org.junit.Test

class GenreTest {
    @Test
    fun `a genre is known by what readers, sites and libraries call it`() {
        val names = mapOf(
            "Fantasy" to Genre.Fantasy,
            "Героическое фэнтези" to Genre.Fantasy,
            "Фантастика" to Genre.ScienceFiction,
            "Science-Fiction & Fantasy" to Genre.ScienceFiction,
            "Science - Biology" to Genre.Science,
            "Детективы" to Genre.Crime,
            "Crime, Thrillers and Mystery" to Genre.Crime,
            "Классика" to Genre.Classics,
            "Classics of Literature" to Genre.Classics,
            "Исторический роман" to Genre.Historical,
            "Historical Novels" to Genre.Historical,
            "История" to Genre.History,
            "Children's books" to Genre.Children,
            "Humour" to Genre.Humour,
            "Art" to Genre.Art,
            "Arthur, King" to null,
            "New York Times bestseller" to null,
            "" to null
        )
        assertThat(names.keys.associateWith(Genre::of)).isEqualTo(names)
    }

    @Test
    fun `books whose files name genres in codes are found by the same names`() =
        assertThat(Genre.entries.map { it.title } - BroadGenres).isEmpty()

    @Test
    fun `a narrow genre belongs to a broad one`() {
        val broad = mapOf(
            "Детективы" to "Crime",
            "Space opera" to "Science fiction",
            "THRILLER" to "Thriller",
            "Contemporary fiction" to "Contemporary fiction",
            "Bees" to "Bees"
        )
        assertThat(broad.keys.associateWith(::broadGenre)).isEqualTo(broad)
    }
}
