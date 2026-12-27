package org.bookduet.library

import com.google.common.truth.Truth.assertThat
import org.bookduet.store.Copy
import org.junit.Test

class CopiesTest {
    private fun copy(id: Long, format: String, saved: String? = null) =
        Copy(id = id, work = 1, source = "s", key = "$id", format = format, saved = saved)

    @Test
    fun `the copy on the phone is read before a better one on a server, and the last one before both`() {
        val copies = listOf(copy(1, "epub"), copy(2, "fb2", "/a"), copy(3, "epub", "/b"), copy(4, "m4b", "/c"))
        assertThat(copies.toRead(last = null).map { it.id }).containsExactly(3L, 2L, 1L).inOrder()
        assertThat(copies.toRead?.id).isEqualTo(3)
        assertThat(copies.toRead(last = 1).first().id).isEqualTo(1)
        assertThat(copies.toRead(last = 4).first().id).isEqualTo(3)
        assertThat(copies.takeLast(1).toRead).isNull()
    }

    @Test
    fun `a zipped book is as good as one that isn't, and strange formats come last`() {
        val copies = listOf("lit", "pdf", "mobi", "azw3", "fb2.zip").mapIndexed { id, name -> copy(id.toLong(), name) }
        assertThat(copies.toRead(last = null).map { it.format })
            .containsExactly("fb2.zip", "azw3", "mobi", "pdf", "lit").inOrder()
    }

    @Test
    fun `the largest copy is heard, one on the phone before it, and one of unknown size last`() {
        val copies = listOf(copy(1, "m4b"), copy(2, "mp3").copy(bytes = 5), copy(3, "m4b").copy(bytes = 9))
        assertThat(copies.toHear?.id).isEqualTo(3)
        assertThat(copies.reversed().toHear?.id).isEqualTo(3)
        assertThat((copies + copy(4, "mp3", "/a")).toHear?.id).isEqualTo(4)
    }
}
