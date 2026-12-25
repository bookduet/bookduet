package org.bookduet.library

import android.content.Context
import android.telephony.TelephonyManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CountryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val country = Country(Settings(database.settings()), context)

    @After
    fun close() = database.close()

    @Test
    fun `the phone's region comes first`() = runTest {
        RuntimeEnvironment.setQualifiers("ru-rDE")
        assertThat(country.now.first()).isEqualTo("DE")
        assertThat(country.chosen.first()).isNull()
    }

    @Test
    fun `a phone without a region has the country of its network`() {
        RuntimeEnvironment.setQualifiers("ru")
        Locale.setDefault(Locale.of("ru"))
        shadowOf(context.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
        assertThat(country.ofPhone()).isEqualTo("FR")
    }

    @Test
    fun `a chosen country stays until it is the phone's again`() = runTest {
        RuntimeEnvironment.setQualifiers("en-rGB")
        country.choose("FR")
        assertThat(country.now.first()).isEqualTo("FR")
        country.choose(null)
        assertThat(country.now.first()).isEqualTo("GB")
    }

    @Test
    fun `a shop follows the reader, has its own country, or the one it sells in`() = runTest {
        RuntimeEnvironment.setQualifiers("en-rGB")
        assertThat(country.of("kobo").first()).isEqualTo("GB")
        assertThat(country.of("litres", listOf("RU")).first()).isEqualTo("RU")
        country.choose("kobo", "IE")
        country.choose("US")
        assertThat(country.of("kobo").first()).isEqualTo("IE")
        country.choose("kobo", null)
        assertThat(country.of("kobo").first()).isEqualTo("US")
    }

    @Test
    fun `names and money are those of the country`() {
        RuntimeEnvironment.setQualifiers("en-rGB")
        assertThat(Country.nameOf("GB")).isEqualTo("United Kingdom")
        assertThat(Country.shortNameOf("GB")).isEqualTo("UK")
        assertThat(Country.inTextOf("GB")).isEqualTo("the United Kingdom")
        assertThat(Country.inTextOf("FR")).isEqualTo("France")
        assertThat(Country.currencyOf("RU")).isEqualTo("₽")
        assertThat(Country.all()).containsAtLeast("GB", "RU", "US")
        assertThat(ShopSite.Amazon.siteIn("GB")).isEqualTo("amazon.co.uk")
        assertThat(ShopSite.Audible.siteIn("RU")).isEqualTo("audible.com")
    }
}
