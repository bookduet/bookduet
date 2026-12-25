package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NamesTest {
    private fun people(vararg names: Pair<String, String>) =
        names.forEach { (said, name) -> assertThat(Names.person(said)).isEqualTo(name) }

    private fun titles(vararg titles: Pair<String, String>) =
        titles.forEach { (said, title) -> assertThat(Names.title(said)).isEqualTo(title) }

    @Test
    fun `a person of a library catalogue is written as on a cover`() = people(
        "London, Jack, 1876-1916" to "Jack London",
        "Tolstoy, Leo, graf, 1828-1910" to "Leo Tolstoy",
        "Homer, 751? BCE-651? BCE" to "Homer",
        "Apostol, P. N. (Pavel Natanovich), 1872-1942" to "P. N. Apostol",
        "Anonymous" to "Anonymous",
        "Sir Arthur Conan Doyle" to "Arthur Conan Doyle",
        "Jack LONDON (1876 - 1916)" to "Jack LONDON",
        "Horatio Alger, Jr." to "Horatio Alger",
        "Alger, Horatio, Jr., 1832-1899" to "Horatio Alger",
        "Alexandre Dumas, fils" to "Alexandre Dumas",
        "Dumas père, Alexandre" to "Alexandre Dumas père",
        "William Strunk, Jr" to "William Strunk",
        "Smith, M. D." to "M. D. Smith"
    )

    @Test
    fun `a Russian loses the father's name, which covers leave out`() = people(
        "Фёдор Михайлович Достоевский" to "Фёдор Достоевский",
        "Анна Андреевна Ахматова" to "Анна Ахматова",
        "Толстой, Лев Николаевич, 1828-1910" to "Лев Толстой",
        "Михаил Булгаков" to "Михаил Булгаков",
        "Абрамович" to "Абрамович"
    )

    @Test
    fun `an author of a Russian book is written in Russian when the name is known`() {
        val said = listOf(
            "Leo Tolstoy",
            "Fyodor Dostoyevsky",
            "Aleksandr Sergeevich Pushkin",
            "Jack London",
            "Булгаков"
        )
        assertThat(said.map(Names::inRussian)).containsExactly(
            "Лев Толстой",
            "Фёдор Достоевский",
            "Александр Пушкин",
            "Jack London",
            "Михаил Булгаков"
        ).inOrder()
    }

    @Test
    fun `a title keeps only what is on the cover`() = titles(
        "Moby Dick; Or, The Whale" to "Moby Dick",
        "Moby Dick, or the Whale" to "Moby Dick",
        "Frankenstein; or, the modern prometheus" to "Frankenstein",
        "White Fang, version 2" to "White Fang",
        "Emma (version 3)" to "Emma",
        "Alice's Adventures in Wonderland, by Lewis Carroll" to "Alice's Adventures in Wonderland",
        "The Adventures of Tom Sawyer, Complete" to "The Adventures of Tom Sawyer",
        "The United States Bill of Rights\nThe Ten Original Amendments" to "The United States Bill of Rights",
        "Step by Step" to "Step by Step",
        "Either, or" to "Either, or",
        "Белая гвардия" to "Белая гвардия"
    )
}
