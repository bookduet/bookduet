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

    @Test
    fun `liking a code is liking all it stands for, and refusing it is refusing no more than that`() {
        fun names(code: String, liked: Boolean) = Taste(3, TasteKind.Genre, code, liked).readable().map { it.name }
        assertThat(names("sf_space", liked = true)).containsExactly("Science fiction", "Space opera").inOrder()
        assertThat(names("sf_space", liked = false)).containsExactly("Space opera")
        assertThat(names("child_det", liked = false)).isEmpty()
        assertThat(names("detective", liked = false)).containsExactly("Detective")
        assertThat(names("sf_humor", liked = false)).isEmpty()
        assertThat(names("sf", liked = false)).containsExactly("Science fiction")
        val author = Taste(3, TasteKind.Author, "sf", true)
        assertThat(author.readable()).containsExactly(author)
    }
}
