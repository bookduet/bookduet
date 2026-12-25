package org.bookduet.screen.reader.file

import com.google.common.truth.Truth.assertThat
import java.nio.charset.Charset
import org.junit.Test

class EncodingsTest {

    private val russian = "Вечером город затих, и только фонарщик шёл по длинной улице. Снег ложился на крыши."

    @Test
    fun `Russian texts of every old encoding are told apart`() {
        listOf("windows-1251", "KOI8-R", "IBM866", "UTF-8").forEach { name ->
            assertThat(encodingOf(russian.toByteArray(Charset.forName(name))).name()).isEqualTo(name)
        }
    }

    @Test
    fun `a western text is read as one`() {
        val french = "Où est passé l'été ? Il était déjà loin, à la fenêtre du château."
        assertThat(encodingOf(french.toByteArray(Charset.forName("windows-1252"))).name()).isEqualTo("windows-1252")
    }

    @Test
    fun `a letter cut in the middle at the end doesn't mislead`() {
        assertThat(encodingOf(russian.toByteArray().let { it.copyOf(it.size - 2) })).isEqualTo(Charsets.UTF_8)
    }

    @Test
    fun `lines broken by hand are joined and others kept`() {
        val typed = List(6) { "This line of a typed text is about as long as all the others here" }
        assertThat(isBrokenByHand(typed + "")).isTrue()
        assertThat(isBrokenByHand(typed.map { it.repeat(4) } + "")).isFalse()
        assertThat(isBrokenByHand(listOf("A short", "poem", "", "goes", "on"))).isFalse()
    }
}
