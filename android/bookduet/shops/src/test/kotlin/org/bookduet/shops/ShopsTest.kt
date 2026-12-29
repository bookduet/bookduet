package org.bookduet.shops

import com.google.common.truth.Truth.assertThat
import org.bookduet.server.BookName
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.junit.Test

class ShopsTest {
    @Test
    fun `the shops the phone knows by itself are those of the reader's country`() {
        val french = waysInto(BookName("Alice", "Lewis Carroll"), "FR")
        assertThat(french.there).isFalse()
        assertThat(french.audiobooks.map { it.name }).containsExactly("Audible")
        assertThat(french.books.first { it.name == "Amazon" }.address).startsWith("https://www.amazon.fr/")
        assertThat((french.books + french.audiobooks).map { it.price }.toSet()).containsExactly(null)
    }

    @Test
    fun `the lowest price is found however its country writes it`() {
        fun cheapest(vararg prices: String?) =
            prices.map { Offer("a", "A", "https://a.example", it, Rights.Kept) }.cheapest()
        assertThat(cheapest("£12.99", null, "£9.99", "£10")).isEqualTo("£9.99")
        assertThat(cheapest("$1,299.50", "$998")).isEqualTo("$998")
        assertThat(cheapest("1 299,50 ₽", "1\u00a0300 ₽")).isEqualTo("1 299,50 ₽")
        assertThat(cheapest("1.500 kr.", "99,5 kr.")).isEqualTo("99,5 kr.")
        assertThat(cheapest("¥1,500", "¥980")).isEqualTo("¥980")
        assertThat(cheapest(null, "free")).isNull()
        assertThat(cheapest()).isNull()
    }
}
