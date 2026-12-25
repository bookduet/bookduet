package org.bookduet.screen.connect

import com.google.common.truth.Truth.assertThat
import org.bookduet.sources.SourceKind.Group
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.junit.Test

class ConnectTest {

    @Test
    fun `an address is taken apart as the app understands it`() {
        assertThat(AddressParts.of("home.example:8444/books"))
            .isEqualTo(AddressParts("home.example", 8444, usualPort = false, "/books", open = false))
        assertThat(AddressParts.of("https://home.example/"))
            .isEqualTo(AddressParts("home.example", 443, usualPort = true, null, open = false))
        assertThat(AddressParts.of("http://192.168.1.20:8080"))
            .isEqualTo(AddressParts("192.168.1.20", 8080, usualPort = false, null, open = true))
        listOf("", " ", "https://", "two words").forEach { assertThat(AddressParts.of(it)).isNull() }
    }

    @Test
    fun `a problem the database remembers is known again`() {
        assertThat(Trouble.of(null)).isNull()
        assertThat(Trouble.of(SourceProblem.Unreachable("home", 1).message)).isEqualTo(Trouble.NoAnswer)
        assertThat(Trouble.of(SourceProblem.WrongLogin().message)).isEqualTo(Trouble.Login)
        assertThat(Trouble.of(SourceProblem.Broken("Answered 500").message)).isEqualTo(Trouble.Other)
    }

    @Test
    fun `servers come in their order, and those with one form together`() {
        val kinds = setOf(
            FormKind("last", 0, place = 9),
            FormKind("tab two", 0, place = 3, together = "tabs"),
            FormKind("first", 0, place = 1),
            FormKind("tab one", 0, place = 2, together = "tabs"),
            FormKind("free", 0, group = Group.Free)
        )
        assertThat(servers(kinds).map { together -> together.map { it.id } })
            .containsExactly(listOf("first"), listOf("tab one", "tab two"), listOf("last")).inOrder()
    }

    @Test
    fun `a form is the drawing it looks like`() {
        assertThat(FormKind("a", 0).drawing()).isEqualTo("I3")
        assertThat(FormKind("a", 0, ways = Way.entries).drawing()).isEqualTo("I5")
        assertThat(FormKind("a", 0, askName = true).drawing()).isEqualTo("I13")
        assertThat(FormKind("a", 0, together = "tabs").drawing()).isEqualTo("I14")
    }
}
