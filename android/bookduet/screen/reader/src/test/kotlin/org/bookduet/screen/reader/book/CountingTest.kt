package org.bookduet.screen.reader.book

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CountingTest {

    @Test
    fun `a place in the recording stays in its chapter of the text`() {
        val chapters = listOf(0.0, 0.4, 0.6).mapIndexed { index, at -> Chapter(index, "Глава ${index + 1}", "", 0, at) }
        assertThat(chapters.within("глава 2", 0.5)).isEqualTo(0.5)
        assertThat(chapters.within("Глава 2", 0.3)).isEqualTo(0.4)
        assertThat(chapters.within("Глава 2", 0.7)).isWithin(0.001).of(0.6)
        assertThat(chapters.within("Another", 0.7)).isEqualTo(0.7)
        assertThat(chapters.within(null, 0.7)).isEqualTo(0.7)
        assertThat(chapters.within("Глава 2", 0.1)).isEqualTo(0.1)
    }

    private val length = Length(characters = 180_000)
    private val chapters = listOf(
        Chapter(0, "Part", "a", 0, 0.1),
        Chapter(1, "One", "b", 1, 0.1),
        Chapter(2, "Two", "c", 1, 0.4)
    )

    private fun spot(start: Double, chapter: Int? = null) = Spot("", start, start + 0.01, chapter)

    @Test
    fun `pages are those of the edition, or as many as the text would fill`() {
        assertThat(length.pages).isEqualTo(100)
        assertThat(Length(180_000, printed = 312).pages).isEqualTo(312)
        assertThat(Length(0).pages).isEqualTo(1)
    }

    @Test
    fun `the first page is 1 and the last is the last`() {
        assertThat(listOf(0.0, 0.0099, 0.01, 0.999, 1.0).map(length::page)).containsExactly(1, 1, 2, 100, 100).inOrder()
        assertThat((0 until 100).map { length.page(it / 100.0) }).isEqualTo((1..100).toList())
    }

    @Test
    fun `time left goes by how fast the reader reads`() {
        assertThat(length.minutes(0.5, 1.0, speed = 1000.0)).isEqualTo(90)
        assertThat(length.minutes(1.0, 0.5, speed = 1000.0)).isEqualTo(0)
        assertThat(Length(0, printed = 20).minutes(0.0, 1.0, speed = 1000.0)).isNull()
    }

    @Test
    fun `the page knows its chapter better than its number does`() {
        assertThat(chapters.current(spot(0.1, chapter = 1))).isEqualTo(1)
        assertThat(chapters.current(spot(0.5))).isEqualTo(2)
        assertThat(chapters.current(spot(0.05))).isNull()
    }

    @Test
    fun `a chapter ends where the next one starts, and a part that starts with it doesn't end it`() {
        assertThat(chapters.endOf(0)).isEqualTo(0.4)
        assertThat(chapters.endOf(2)).isEqualTo(1.0)
        assertThat((chapters + Chapter(3, "Three", "d", 1)).endOf(0)).isNull()
    }

    @Test
    fun `the speed is learnt from pages that were read, not from those passed over or left open`() {
        assertThat(learnt(1000.0, 1800.0, 60_000)).isGreaterThan(1000.0)
        assertThat(learnt(1000.0, 1800.0, 1_000)).isEqualTo(1000.0)
        assertThat(learnt(1000.0, 1800.0, 3_600_000)).isEqualTo(1000.0)
    }
}
