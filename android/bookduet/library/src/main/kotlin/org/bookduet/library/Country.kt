package org.bookduet.library

import android.app.LocaleManager
import android.content.Context
import android.icu.text.DisplayContext
import android.icu.text.LocaleDisplayNames
import android.icu.util.Currency
import android.icu.util.ULocale
import android.os.LocaleList
import android.telephony.TelephonyManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * The country whose shops, prices, bestsellers and free books the reader sees, as two letters: "GB". It is the phone's
 * until the reader chooses another. One shop can have a country of its own.
 */
@SingleIn(AppScope::class)
@Inject
class Country(private val settings: Settings, private val context: Context) {

    /** The phone's, from its language settings, else from the network or the SIM. None of them asks where it is. */
    fun ofPhone(): String {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val region = context.getSystemService(LocaleManager::class.java).systemLocales[0]?.country
        return listOf(region, phone?.networkCountryIso, phone?.simCountryIso, Locale.getDefault().country)
            .firstOrNull { it?.length == 2 }?.uppercase() ?: Fallback
    }

    /** What the reader chose. Null while it is the phone's. */
    val chosen: Flow<String?> = settings.of(Mine).map { it.ifEmpty { null } }

    val now: Flow<String> = chosen.map { it ?: ofPhone() }

    /** Null goes back to the phone's. */
    suspend fun choose(country: String?) = settings.set(Mine, country.orEmpty())

    /** The country of [shop]: its own, else the reader's, else the first of those it [sellsIn], empty for all. */
    fun of(shop: String, sellsIn: List<String> = emptyList()): Flow<String> =
        combine(settings.of(own(shop)), now) { own, mine ->
            own.ifEmpty { mine.takeIf { sellsIn.isEmpty() || it in sellsIn } ?: sellsIn.first() }
        }

    /** Gives [shop] a country of its own; null takes it away. */
    suspend fun choose(shop: String, country: String?) = settings.set(own(shop), country.orEmpty())

    private fun own(shop: String) = choice("country.$shop", "")

    companion object {
        private val Mine = choice("country", "")
        private const val Fallback = "GB"

        /** What the reader reads in, as well as the phone can tell: "ru", "en". */
        fun languages(): List<String> =
            LocaleList.getDefault().let { all -> List(all.size()) { all[it].language } }.distinct()

        /** Every country, by its name in the reader's language. */
        fun all(): List<String> =
            Locale.getISOCountries().sortedWith(compareBy(java.text.Collator.getInstance(), ::nameOf))

        /** "United Kingdom" */
        fun nameOf(country: String): String = Locale.forLanguageTag("und-$country").displayCountry

        /** "the United Kingdom", for the middle of a sentence. */
        fun inTextOf(country: String): String {
            val name = nameOf(country)
            return if (country in WithArticle && Locale.getDefault().language == "en") "the $name" else name
        }

        private val WithArticle = setOf("GB", "US", "NL", "AE", "PH", "CF", "DO", "BS", "GM", "MV")

        /** "UK" */
        fun shortNameOf(country: String): String =
            LocaleDisplayNames.getInstance(ULocale.getDefault(), DisplayContext.LENGTH_SHORT).regionDisplayName(country)

        /** "₽". Null for a country without money of its own, such as Antarctica. */
        fun currencyOf(country: String): String? = Currency.getInstance(ULocale("", country))
            ?.getName(ULocale.getDefault(), Currency.NARROW_SYMBOL_NAME, null)
    }
}
