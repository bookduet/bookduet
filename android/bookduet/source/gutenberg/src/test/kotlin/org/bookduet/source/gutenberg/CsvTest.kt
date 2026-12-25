package org.bookduet.source.gutenberg

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CsvTest {
    @Test
    fun `quotes keep commas, lines and quotes together`() {
        val rows = csv("a,\"b, c\",\"d\ne\"\r\n\"\"\"f\"\" g\",,h".reader()).toList()
        assertThat(rows).containsExactly(listOf("a", "b, c", "d\ne"), listOf("\"f\" g", "", "h")).inOrder()
    }
}
