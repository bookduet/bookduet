package org.bookduet.history.livelib

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test

class LiveLibTest {

    private fun file(name: String) = HistoryFile(name) { javaClass.getResourceAsStream("/$name")!! }

    @Test
    fun `reads the table of livelib-exporter`() {
        assertThat(LiveLib().read(file("exporter.csv"))).containsExactly(
            FoundPast("Белая гвардия", "Михаил Булгаков", finishedOn = LocalDate.of(2025, 5, 3), stars = 4.5),
            FoundPast("Двенадцать стульев", "Илья Ильф", finished = true)
        ).inOrder()
    }

    @Test
    fun `reads the table of LivelibExport`() {
        val books = LiveLib().read(file("export.csv"))!!
        assertThat(books.map { it.title }).containsExactly("Белая гвардия", "Ампир В").inOrder()
        assertThat(books.map { it.stars }).containsExactly(5.0, null).inOrder()
    }

    @Test
    fun `never asks the site`() {
        assertThat(LiveLib().open).isFalse()
    }
}
