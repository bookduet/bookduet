package org.bookduet.sharing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MergedTest {

    private fun merged(mine: String?, theirs: String?, base: String?) =
        Merged(mine.toMap(), theirs.toMap(), base.toMap()).run { Triple(all["a"], tell, take) }

    private fun String?.toMap() = this?.let { mapOf("a" to it) }.orEmpty()

    private val nothing = emptyMap<String, String?>()

    @Test
    fun `what both say needs no telling`() {
        assertThat(merged("1", "1", null)).isEqualTo(Triple("1", nothing, nothing))
        assertThat(merged(null, null, "1")).isEqualTo(Triple(null, nothing, nothing))
    }

    @Test
    fun `what only one of them changed goes to the other, also that it is gone`() {
        assertThat(merged("2", "1", "1")).isEqualTo(Triple("2", mapOf("a" to "2"), nothing))
        assertThat(merged("1", "2", "1")).isEqualTo(Triple("2", nothing, mapOf("a" to "2")))
        assertThat(merged(null, "1", "1")).isEqualTo(Triple(null, mapOf("a" to null), nothing))
        assertThat(merged("1", null, "1")).isEqualTo(Triple(null, nothing, mapOf("a" to null)))
    }

    @Test
    fun `where both did, the phone's word counts, unless it has none any more`() {
        assertThat(merged("2", "3", "1")).isEqualTo(Triple("2", mapOf("a" to "2"), nothing))
        assertThat(merged("2", "3", null)).isEqualTo(Triple("2", mapOf("a" to "2"), nothing))
        assertThat(merged(null, "3", "1")).isEqualTo(Triple("3", nothing, mapOf("a" to "3")))
        assertThat(merged("2", null, "1")).isEqualTo(Triple("2", mapOf("a" to "2"), nothing))
    }
}
