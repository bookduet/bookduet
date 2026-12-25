package org.bookduet.sources

import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test

class AddressTest {

    private fun typed(text: String) = addressesOf(text).map { it.toString() }

    @Test
    fun `an address without a scheme is tried encrypted first`() = assertThat(typed("home.example:8444/books/"))
        .containsExactly("https://home.example:8444/books", "http://home.example:8444/books").inOrder()

    @Test
    fun `an address with a scheme is taken as it is`() {
        assertThat(typed(" http://192.168.1.20:8080 ")).containsExactly("http://192.168.1.20:8080/")
        assertThat(typed("HTTPS://Home.Example/x/?a=b#c")).containsExactly("https://home.example/x?a=b")
    }

    @Test
    fun `what is no address gives none`() =
        listOf("", "home example", "ftp://home.example", "https://", "me:secret@home.example", "home.example:0")
            .forEach { assertThat(typed(it)).isEmpty() }

    @Test
    fun `a home network is known by its address`() {
        val home = listOf("192.168.1.20", "10.0.0.2", "172.20.1.1", "100.101.1.2", "nas", "nas.local", "[fd12::1]")
        home.forEach { assertThat(isHome("http://$it".toHttpUrl().host)).isTrue() }
        listOf("home.example", "8.8.8.8", "172.32.0.1", "[2001:db8::1]")
            .forEach { assertThat(isHome("http://$it".toHttpUrl().host)).isFalse() }
    }

    @Test
    fun `only what is under an address belongs to it`() {
        val base = "https://home.example:8444/books".toHttpUrl()
        assertThat("https://home.example:8444/books/api".toHttpUrl().isUnder(base)).isTrue()
        assertThat("https://home.example:8444/bookshelf".toHttpUrl().isUnder(base)).isFalse()
        assertThat("http://home.example:8444/books/api".toHttpUrl().isUnder(base)).isFalse()
        assertThat("https://home.example:8444/x".toHttpUrl().isUnder("https://home.example:8444/".toHttpUrl())).isTrue()
    }

    @Test
    fun `an address moves from one server address to the other`() = assertThat(
        "https://home.example/books/api/x?y=%D0%B0".toHttpUrl()
            .moved("https://home.example/books".toHttpUrl(), "http://nas:3000/".toHttpUrl()).toString()
    ).isEqualTo("http://nas:3000/api/x?y=%D0%B0")
}
