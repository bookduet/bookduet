package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FactsTest {
    @Test
    fun `a language is known by its code, in two letters or three, or by its name`() {
        listOf("ru", "rus", "ru-RU", "Russian", "русский").forEach { assertThat(Facts.language(it)).isEqualTo("ru") }
        assertThat(Facts.language("ger")).isEqualTo("de")
        listOf(null, "", "und", "mul").forEach { assertThat(Facts.language(it)).isNull() }
    }

    @Test
    fun `a language has more names than one`() {
        assertThat(Facts.names("nl")).containsExactly("nld", "dut", "dutch", "nederlands")
    }

    @Test
    fun `a text loses its tags and keeps its paragraphs`() {
        assertThat(Facts.plain("<p>Киев,\n 1918.</p><p>&laquo;Да&raquo; &#1072;&nbsp;&amp;<br/>x &lt;</p>"))
            .isEqualTo("Киев, 1918.\n«Да» а &\nx <")
        assertThat(Facts.plain("<p></p>")).isNull()
    }

    @Test
    fun `dates and times are read as servers write them`() {
        assertThat(Facts.year("1925-01-01T00:00:00+00:00")).isEqualTo(1925)
        assertThat(Facts.year("0101-01-01T00:00:00+00:00")).isNull()
        assertThat(Facts.year("0001-01-01")).isNull()
        listOf("2026-12-24T21:05:00Z", "2026-12-24T22:05:00+01:00", "2026-12-24T21:05:00", "2026-12-24T21:05:00.000")
            .forEach { assertThat(Facts.millis(it)).isEqualTo(1_798_146_300_000) }
        assertThat(Facts.millis("yesterday")).isNull()
    }
}
