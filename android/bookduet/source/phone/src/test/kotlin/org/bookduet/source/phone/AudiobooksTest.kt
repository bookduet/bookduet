package org.bookduet.source.phone

import com.google.common.truth.Truth.assertThat
import org.bookduet.store.FolderFile
import org.junit.Test

class AudiobooksTest {

    private fun track(name: String, album: String? = null, disc: String = "") =
        Track(FolderFile("s", "$disc/$name", "", name, 1, 1, ""), Info(album = album), disc)

    private fun books(vararg tracks: Track, isPicked: Boolean = false) =
        audiobooksIn(tracks.toList(), isPicked).map { book -> book.tracks.map { it.file.key.removePrefix("/") } }

    @Test
    fun `a folder of files without tags is one book in the order people count in`() {
        assertThat(books(track("10.mp3"), track("2.mp3"), track("1 Start.mp3")))
            .containsExactly(listOf("1 Start.mp3", "2.mp3", "10.mp3"))
    }

    @Test
    fun `the folder that was picked may hold any books`() {
        assertThat(books(track("Dune.mp3"), track("Emma.mp3"), isPicked = true))
            .containsExactly(listOf("Dune.mp3"), listOf("Emma.mp3"))
        assertThat(books(track("Dune 2.mp3"), track("Emma.mp3"), track("Dune 1.mp3"), isPicked = true))
            .containsExactly(listOf("Dune 1.mp3", "Dune 2.mp3"), listOf("Emma.mp3"))
    }

    @Test
    fun `an album is a book, and a file that lost its tag belongs to the only one`() {
        assertThat(books(track("a.mp3", "Dune"), track("b.mp3"), track("c.mp3", "dune!")))
            .containsExactly(listOf("a.mp3", "b.mp3", "c.mp3"))
        assertThat(books(track("a.mp3", "Dune"), track("b.mp3", "Emma"), track("c.mp3", "Dune"), isPicked = true))
            .containsExactly(listOf("a.mp3", "c.mp3"), listOf("b.mp3"))
    }

    @Test
    fun `a number in an album's name is part of it, that of a disc isn't`() {
        assertThat(books(track("a.mp3", "Метро 2033"), track("b.mp3", "Метро 2034"))).hasSize(2)
        assertThat(books(track("a.mp3", "1984"), track("b.mp3", "2001"))).hasSize(2)
        assertThat(
            books(track("a.mp3", "Dune (Disc 1)"), track("b.mp3", "Dune, CD 2"), track("c.mp3", "Dune [диск 3]"))
        ).hasSize(1)
        assertThat(books(track("a.mp3", "Dune (Disc 1 of 3)"), track("b.mp3", "Dune (Disc 2 of 3)"))).hasSize(1)
        assertThat(books(track("a.mp3", "Дюна, диск 1 из 12"), track("b.mp3", "Дюна, диск 12/12"))).hasSize(1)
        assertThat(
            books(track("a.mp3", "Dune (Disc 1) (Unabridged)"), track("b.mp3", "Dune (Disc 2) (Unabridged)"))
        ).hasSize(1)
        assertThat(books(track("a.mp3", "ABCD 1"), track("b.mp3", "ABCD 2"))).hasSize(2)
    }

    @Test
    fun `discs follow each other`() {
        assertThat(books(track("1.mp3", disc = "CD10"), track("2.mp3", disc = "CD2"), track("1.mp3", disc = "CD2")))
            .containsExactly(listOf("CD2/1.mp3", "CD2/2.mp3", "CD10/1.mp3"))
        assertThat(listOf("CD1", "Disc 2", "Диск 3", "часть_4").all(::isDisc)).isTrue()
        assertThat(listOf("Discworld 1", "Party", "CD", "Part").any(::isDisc)).isFalse()
    }

    @Test
    fun `an M4B is a whole book, unless it says it is a part`() {
        assertThat(
            books(track("Foundation.m4b", "Foundation"), track("Second Foundation.m4b", "Foundation"))
        ).hasSize(2)
        assertThat(books(track("Dune 1.m4b", "Dune"), track("Dune 2.m4b", "Dune"))).hasSize(1)
        assertThat(books(track("1.mp3"), track("2.mp3"), track("Dune.m4b"))).hasSize(2)
    }
}
