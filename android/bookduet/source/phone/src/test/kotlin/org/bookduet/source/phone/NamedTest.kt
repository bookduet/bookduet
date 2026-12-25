package org.bookduet.source.phone

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NamedTest {

    @Test
    fun `a file's name tells title and author`() {
        assertThat(namedBy("Edgar Allan Poe - The Raven")).isEqualTo(Named("The Raven", "Edgar Allan Poe"))
        assertThat(namedBy("Чехов_-_Каштанка")).isEqualTo(Named("Каштанка", "Чехов"))
        assertThat(namedBy("Zelazny - Amber 01 - Nine Princes")).isEqualTo(Named("Nine Princes", "Zelazny"))
        assertThat(namedBy("The Raven - Edgar Allan Poe", listOf("Edgar Allan Poe", "The Raven (12)")))
            .isEqualTo(Named("The Raven", "Edgar Allan Poe"))
        assertThat(namedBy("01 - The Raven")).isEqualTo(Named("The Raven", null))
        assertThat(namedBy("The Raven")).isEqualTo(Named("The Raven", null))
        assertThat(namedBy("1984")).isEqualTo(Named("1984", null))
        assertThat(namedBy(" - ")).isEqualTo(Named(" - ", null))
    }

    @Test
    fun `a surname before a comma goes last`() {
        assertThat(personOf("Carroll, Lewis")).isEqualTo("Lewis Carroll")
        assertThat(personOf("Ann Lee, Bob Ray")).isEqualTo("Ann Lee, Bob Ray")
        assertThat(personOf("Лев Толстой")).isEqualTo("Лев Толстой")
        assertThat(personOf("Plato,")).isEqualTo("Plato,")
    }

    @Test
    fun `numbers in names are counted, not spelled`() {
        assertThat(listOf("Part 10", "Part 2", "part 1", "Part 1b", "00000000000000000000003").sortedWith(Naturally))
            .containsExactly("00000000000000000000003", "part 1", "Part 1b", "Part 2", "Part 10").inOrder()
    }

    @Test
    fun `Russian tags that say they are Western are read as Russian`() {
        fun broken(text: String) = String(text.toByteArray(Cyrillic), Charsets.ISO_8859_1)
        assertThat(repaired(broken("Антон Чехов"))).isEqualTo("Антон Чехов")
        assertThat(repaired(broken("Глава 1. Дурное поведение (mp3)"))).isEqualTo("Глава 1. Дурное поведение (mp3)")
        listOf(
            "Émile Zola",
            "Les misérables",
            "Каштанка",
            "Ångström",
            "Été",
            "Öö",
            ""
        ).forEach { assertThat(repaired(it)).isEqualTo(it) }
    }

    @Test
    fun `text loses the marks of its form`() {
        assertThat(plainOf("<p>A &amp; B</p>\n<p>C<br/>D &lt;3</p>")).isEqualTo("A & B\n\nC\nD <3")
        assertThat(plainOf("<p> </p>")).isNull()
    }

    @Test(timeout = 5_000)
    fun `marks that never end take no time`() {
        val open = "<".repeat(200_000)
        assertThat(plainOf("$open<b>x")).isEqualTo("${open}x")
        assertThat(plainOf(open)).isEqualTo(open)
    }

    @Test
    fun `dates and numbers are found however they are written`() {
        assertThat(listOf("1865-11-26", "26 Nov 1865", "1865", "0101-01-01T00:00:00", "1000", "x", null).map(::yearOf))
            .containsExactly(1865, 1865, 1865, null, null, null, null).inOrder()
        assertThat(listOf("urn:isbn:978-0-00-000000-2", "0306406152", "urn:uuid:1", null).map(::isbnOf))
            .containsExactly("9780000000002", "0306406152", null, null).inOrder()
    }

    @Test
    fun `pages are counted in letters, not in bytes`() {
        assertThat(pagesOf(180_000, "The Raven")).isEqualTo(100)
        assertThat(pagesOf(324_000, "Каштанка")).isEqualTo(100)
        assertThat(pagesOf(180_000, "Каштанка", oneByte = true)).isEqualTo(100)
        assertThat(pagesOf(5, "x")).isEqualTo(1)
        assertThat(pagesOf(0, "x")).isNull()
    }
}
