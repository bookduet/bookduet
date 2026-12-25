package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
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
}
