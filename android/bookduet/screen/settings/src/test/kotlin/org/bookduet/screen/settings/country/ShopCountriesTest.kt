package org.bookduet.screen.settings.country

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.bookduet.library.Country
import org.bookduet.library.Settings
import org.bookduet.screen.settings.ToldAdvice
import org.bookduet.screen.settings.newDatabase
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.InfoSources
import org.bookduet.server.Told
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShopCountriesTest {

    private val database = newDatabase()
    private val country = Country(Settings(database.settings()), ApplicationProvider.getApplicationContext<Context>())
    private val advice = object : Advice by ToldAdvice() {
        override fun sources() = flowOf(
            Told(
                InfoSources(
                    listOf(
                        shop("amazon-shop"),
                        shop("litres-shop", listOf("RU")),
                        shop("kobo"),
                        shop("off", listOf("RU"), on = false),
                        InfoSource("fantlab", "FantLab", InfoSource.Kind.Ratings, on = true)
                    )
                ),
                0
            )
        )
    }

    private fun shop(id: String, countries: List<String> = emptyList(), on: Boolean = true) =
        InfoSource(id, id, InfoSource.Kind.Shop, on, countries = countries)

    @After
    fun close() = database.close()

    private suspend fun rows() = ShopCountries(country, advice).all.first { it.isNotEmpty() }
        .map { Triple(it.name, it.country, it.site) }

    @Test
    fun `a shop is named when its country isn't the reader's, or decides its site`() = runTest {
        assertThat(rows()).containsExactly(
            Triple("litres-shop", "RU", null),
            Triple("Amazon", "GB", "amazon.co.uk"),
            Triple("Audible", "GB", "audible.co.uk")
        ).inOrder()
        country.choose("RU")
        country.choose("kobo", "DE")
        country.choose("audible", "DE")
        assertThat(rows()).containsExactly(
            Triple("kobo", "DE", null),
            Triple("Amazon", "RU", "amazon.com"),
            Triple("Audible", "DE", "audible.de")
        ).inOrder()
    }
}
