package org.bookduet.store

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GenreCodesTest {
    @Test
    fun `codes of FB2 files become names, the broad one first`() {
        assertThat(genresIn(listOf("sf_cyberpunk", "sf"))).containsExactly("Science fiction", "Cyberpunk").inOrder()
        assertThat(genresIn(listOf("det_classic"))).containsExactly("Crime", "Detective", "Classics").inOrder()
        assertThat(genresIn(listOf("prose_contemporary"))).containsExactly("Contemporary fiction")
    }

    @Test
    fun `names stay as they are, each once`() =
        assertThat(genresIn(listOf("Детективы", "Космоопера", "детективы", " ")))
            .containsExactly("Детективы", "Космоопера").inOrder()

    @Test
    fun `what no reader could read is left out`() =
        assertThat(genresIn(listOf("obrjad_new", "061_1", "www.example.org", "http://example.org/", "a@example.org")))
            .isEmpty()
}
