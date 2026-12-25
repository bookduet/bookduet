package org.bookduet.player

import com.google.common.truth.Truth.assertThat
import org.bookduet.player.Line.Chapter
import org.junit.Test

class LineTest {
    private val three =
        Line(listOf(1_000, 2_000, 3_000), listOf(Chapter("a", 0), Chapter("b", 1_500), Chapter("c", 3_000)))

    @Test
    fun `parts make one line of time`() {
        assertThat(three.total).isEqualTo(6_000)
        assertThat(three.at(Spot(1, 500))).isEqualTo(1_500)
        assertThat(three.spotAt(1_500)).isEqualTo(Spot(1, 500))
    }

    @Test
    fun `where one part ends the next one starts`() {
        assertThat(three.spotAt(0)).isEqualTo(Spot(0, 0))
        assertThat(three.spotAt(999)).isEqualTo(Spot(0, 999))
        assertThat(three.spotAt(1_000)).isEqualTo(Spot(1, 0))
        assertThat(three.spotAt(3_000)).isEqualTo(Spot(2, 0))
    }

    @Test
    fun `outside the book is its start or its end`() {
        assertThat(three.spotAt(-5)).isEqualTo(Spot(0, 0))
        assertThat(three.spotAt(99_000)).isEqualTo(Spot(2, 3_000))
        assertThat(three.at(Spot(0, 4_000))).isEqualTo(1_000)
    }

    @Test
    fun `every spot comes back from its time`() {
        for (at in 0L..6_000L step 7) assertThat(three.at(three.spotAt(at))).isEqualTo(at)
    }

    @Test
    fun `an empty part is skipped`() {
        assertThat(Line(listOf(0, 0, 5), emptyList()).spotAt(0)).isEqualTo(Spot(2, 0))
    }

    @Test
    fun `chapters cross the ends of parts`() {
        assertThat(three.chapterAt(1_499)).isEqualTo(0)
        assertThat(three.chapterAt(1_500)).isEqualTo(1)
        assertThat(three.endOf(1)).isEqualTo(3_000)
        assertThat(three.endOf(2)).isEqualTo(6_000)
    }

    @Test
    fun `a book without chapters is one, and one that starts late has one before it`() {
        assertThat(Line(listOf(10), emptyList()).chapters).containsExactly(Chapter(null, 0))
        assertThat(Line(listOf(10), listOf(Chapter("a", 4))).chapters)
            .containsExactly(Chapter(null, 0), Chapter("a", 4)).inOrder()
    }

    @Test
    fun `a guessed length counts by how far it is`() {
        assertThat(three.at(Spot(1, 2_000), really = 4_000)).isEqualTo(2_000)
    }

    @Test
    fun `a place in the text stays in its chapter`() {
        val line = Line(listOf(100), listOf(Chapter("Глава 1", 0), Chapter("Глава 2", 40), Chapter("Глава 3", 60)))
        assertThat(line.atFraction(0.5, "глава 2.")).isEqualTo(50)
        assertThat(line.atFraction(0.3, "Глава 2")).isEqualTo(40)
        assertThat(line.atFraction(0.7, "Глава 2")).isEqualTo(59)
        assertThat(line.atFraction(0.7, "Unknown")).isEqualTo(70)
        assertThat(line.atFraction(1.0, "Глава 3")).isEqualTo(99)
        assertThat(line.atFraction(0.1, "Глава 3")).isEqualTo(10)
    }

    @Test
    fun `a fraction and a time are the same place`() {
        assertThat(three.fractionAt(3_000)).isEqualTo(0.5)
        assertThat(three.atFraction(0.5)).isEqualTo(3_000)
        assertThat(Line(listOf(0), emptyList()).fractionAt(5)).isEqualTo(0.0)
    }
}
