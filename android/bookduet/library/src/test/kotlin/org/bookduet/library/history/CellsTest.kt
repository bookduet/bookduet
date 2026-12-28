package org.bookduet.library.history

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.LocalDate
import org.junit.Test

class CellsTest {

    @Test
    fun `a day is read however it is written`() {
        listOf(
            "2025-05-03", "2025/05/03", "2025-05-03T21:14:05Z", "2025-05-03 21:14:05 UTC", "3.5.2025", "03/05/2025",
            "3/5/25", "13/2025", "3 May 2025", "May 3, 2025", "Saturday, May 3, 2025 9:14:05 PM", "3 мая 2025 г.",
            "Добавлено: суббота, 3 мая 2025 г. в 15:54:52", "3 mai 2025", "3. Mai 2025", "20250503", "45780", "45780.5",
            "1746306000000", "1746306000"
        ).filter { it != "13/2025" }.forEach {
            assertWithMessage(it).that(dayOf(it)).isEqualTo(LocalDate.of(2025, 5, 3))
        }
        assertThat(dayOf("05/13/2025")).isEqualTo(LocalDate.of(2025, 5, 13))
        assertThat(dayOf("03/05/2025", dayFirst = false)).isEqualTo(LocalDate.of(2025, 3, 5))
    }

    @Test
    fun `what isn't a day stays unknown`() {
        val unclear =
            listOf("", "soon", "2025", "31.02.2025", "99/99/9999", "0000-00-00", "13/2025", "May", "12", "1.1.0001")
        unclear.forEach { assertWithMessage(it).that(dayOf(it)).isNull() }
    }

    @Test
    fun `one clear day tells the order of all`() {
        assertThat(dayFirstIn(sequenceOf("", "03/05/2025", "25/12/2024"))).isTrue()
        assertThat(dayFirstIn(sequenceOf("03/05/2025", "12/25/2024"))).isFalse()
        assertThat(dayFirstIn(sequenceOf("03/05/2025", "2024-12-25"))).isNull()
    }

    @Test
    fun `ratings come to our scale`() {
        assertThat(starsOf("4")).isEqualTo(4.0)
        assertThat(starsOf("8", 10)).isEqualTo(4.0)
        assertThat(starsOf("4,25")).isEqualTo(4.25)
        assertThat(starsOf("7/10")).isEqualTo(3.5)
        assertThat(starsOf("★★★")).isEqualTo(3.0)
        listOf("0", "", "11", "-1", "good", "NaN").forEach { assertWithMessage(it).that(starsOf(it, 10)).isNull() }
    }

    @Test
    fun `an ISBN is checked, and the short one made long`() {
        assertThat(isbnOf("978-1-250-31319-5")).isEqualTo("9781250313195")
        assertThat(isbnOf("0-306-40615-2")).isEqualTo("9780306406157")
        listOf("9.78125E+12", "9781250313190", "B00ABCDE12", "", "123").forEach {
            assertWithMessage(it).that(isbnOf(it)).isNull()
        }
    }

    @Test
    fun `what a shop adds to a title goes`() {
        assertThat(titleAndSeries("Harrow the Ninth (The Locked Tomb, #2)"))
            .isEqualTo("Harrow the Ninth" to "The Locked Tomb")
        assertThat(titleAndSeries("Dune (Dune Chronicles Book 1)")).isEqualTo("Dune" to "Dune Chronicles")
        assertThat(titleAndSeries("The Station (The Outposts Book Ten)")).isEqualTo("The Station" to "The Outposts")
        assertThat(titleAndSeries("Идиот (Russian Edition)")).isEqualTo("Идиот" to null)
        assertThat(titleAndSeries("Emma (Unabridged)")).isEqualTo("Emma" to null)
        assertThat(titleAndSeries("Catch-22 (a novel)")).isEqualTo("Catch-22 (a novel)" to null)
    }

    @Test
    fun `a title may say which book of its series it is`() {
        assertThat(numberInSeries("Dune (Dune Chronicles #1) (Kindle Edition)")).isEqualTo(1)
        assertThat(numberInSeries("The Station (The Outposts Book Ten)")).isEqualTo(10)
        assertThat(numberInSeries("Two in one (Ships, Books 1-2)")).isNull()
        assertThat(numberInSeries("Emma")).isNull()
    }

    @Test
    fun `an author has the first name first`() {
        assertThat(authorOf("Christie, Agatha")).isEqualTo("Agatha Christie")
        assertThat(authorOf("Достоевский, Федор Михайлович")).isEqualTo("Федор Михайлович Достоевский")
        assertThat(authorOf("Neil Gaiman, Terry Pratchett")).isEqualTo("Neil Gaiman")
        assertThat(authorOf("Le Guin, Ursula K.", lastFirst = true)).isEqualTo("Ursula K. Le Guin")
        assertThat(authorOf("Ильф, Илья; Петров, Евгений")).isEqualTo("Илья Ильф")
        assertThat(authorOf("")).isEmpty()
    }
}
