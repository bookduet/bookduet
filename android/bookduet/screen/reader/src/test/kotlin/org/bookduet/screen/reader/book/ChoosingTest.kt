package org.bookduet.screen.reader.book

import com.google.common.truth.Truth.assertThat
import org.bookduet.store.Copy
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.Test

class ChoosingTest {

    private fun copy(id: Long, format: String, saved: String? = null) =
        Copy(id = id, work = 1, source = "s", key = "$id", format = format, saved = saved)

    private fun place(device: String, fraction: Double, seenAt: Long, kind: PlaceKind = PlaceKind.Text) =
        Place(1, device, kind, fraction, "", seenAt = seenAt)

    @Test
    fun `the copy on the phone is read before a better one on a server, and the reader's wish before both`() {
        val copies = listOf(copy(1, "epub"), copy(2, "fb2", "/a"), copy(3, "epub", "/b"), copy(4, "m4b", "/c"))
        assertThat(copyToRead(copies, null)?.id).isEqualTo(3)
        assertThat(copyToRead(copies, 1)?.id).isEqualTo(1)
        assertThat(copyToRead(copies, 4)?.id).isEqualTo(3)
        assertThat(copyToRead(copies.takeLast(1), null)).isNull()
    }

    @Test
    fun `another device is asked about only when it is further, and once`() {
        val mine = place(Place.ThisDevice, 0.2, seenAt = 100)
        fun asked(vararg there: Place) = furtherElsewhere(mine, there.toList() + mine)?.device
        assertThat(asked(place("tablet", 0.5, 200))).isEqualTo("tablet")
        // The book may have been opened here since, offline, without a word about the tablet.
        assertThat(asked(place("tablet", 0.5, 50))).isEqualTo("tablet")
        assertThat(asked(place("tablet", 0.5, 200).copy(answered = true))).isNull()
        assertThat(asked(place("tablet", 0.5, 200).copy(answered = true), place("kobo", 0.4, 50))).isEqualTo("kobo")
        assertThat(asked(place("tablet", 0.1, 200))).isNull()
        assertThat(asked(place("tablet", 0.2001, 200))).isNull()
        assertThat(asked(place("tablet", 0.5, 200, PlaceKind.Audio))).isEqualTo("tablet")
        assertThat(asked(place("tablet", 0.21, 200, PlaceKind.Audio))).isNull()
        assertThat(asked(place("tablet", 0.5, 200), place("kobo", 0.7, 150))).isEqualTo("kobo")
    }

    @Test
    fun `what was heard elsewhere is gone to in the text, where the server knows the word`() {
        val heard = place("tablet", 0.52, 200, PlaceKind.Audio)
        val word = place("tablet", 0.5, 199)
        assertThat(furtherElsewhere(null, listOf(heard, word))).isEqualTo(word)
        val earlier = place("tablet", 0.4, 100_000)
        assertThat(furtherElsewhere(null, listOf(heard, earlier))).isEqualTo(heard)
    }
}
