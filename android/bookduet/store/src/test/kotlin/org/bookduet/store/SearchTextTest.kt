package org.bookduet.store

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SearchTextTest {

    @Test
    fun `letters with and without marks are the same`() {
        assertThat(plainText("Ёлка")).isEqualTo(plainText("елка"))
        assertThat(plainText("ТОЛСТОЙ")).isEqualTo(plainText("Толстой"))
        assertThat(plainText("Emily Brontë")).isEqualTo("emily bronte")
    }

    @Test
    fun `punctuation separates words`() =
        assertThat(plainText("  Война и мир. Том 1—2 (сборник)")).isEqualTo("воина и мир том 1 2 сборник")

    @Test
    fun `a search is the beginning of each word, whatever was typed`() {
        assertThat(matchOf("тол вой")).isEqualTo("\"тол*\" \"вои*\"")
        assertThat(matchOf("\"a\" OR b* -c")).isEqualTo("\"a*\" \"or*\" \"b*\" \"c*\"")
        assertThat(matchOf(" «—» ")).isNull()
    }

    @Test
    fun `an apostrophe may be typed in any way or left out`() {
        listOf("О'Генри", "О‘Генри", "О’Генри", "О\u02BCГенри").forEach {
            assertThat(wordsOf("$it. Дары")).isEqualTo("о генри дары огенри")
        }
        assertThat(matchOf("об\u02BC")).isEqualTo("\"об*\"")
        assertThat(wordsOf("д'Артаньян")).contains(" артаньян")
    }

    @Test
    fun `Chinese and Japanese are found by any of their letters`() {
        assertThat(wordsOf("战争与和平 2")).isEqualTo("战 争 与 和 平 2")
        assertThat(matchOf("の森")).isEqualTo("\"の*\" \"森*\"")
    }

    @Test
    fun `a pasted page is cut`() =
        assertThat(matchOf("слово ".repeat(5_000))!!.split(' ')).hasSize(20)
}
