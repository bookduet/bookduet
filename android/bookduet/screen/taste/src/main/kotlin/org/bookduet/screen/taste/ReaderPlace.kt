package org.bookduet.screen.taste

import android.icu.util.TimeZone
import android.os.LocaleList
import dev.zacsweers.metro.Inject
import java.time.Clock
import java.util.Locale

/** Where the reader is and what they read in, as well as the phone can tell without asking. */
@Inject
class ReaderPlace(private val clock: Clock) {

    /** By the time zone: a phone in Russian is as likely to be in London as in Moscow. */
    val country: String
        get() = try {
            TimeZone.getRegion(clock.zone.id).takeIf { it.all(Char::isLetter) } ?: Locale.getDefault().country
        } catch (_: IllegalArgumentException) {
            Locale.getDefault().country
        }

    val languages: List<String>
        get() = LocaleList.getDefault().let { all -> List(all.size()) { all[it].language } }.distinct()

    /** Where Amazon keeps the data of a reader there. */
    val amazon: String get() = "amazon.${Amazons[country] ?: "com"}"

    private companion object {
        val Amazons = mapOf(
            "GB" to "co.uk", "DE" to "de", "AT" to "de", "FR" to "fr", "IT" to "it", "ES" to "es", "NL" to "nl",
            "BE" to "com.be", "PL" to "pl", "SE" to "se", "IE" to "ie", "TR" to "com.tr", "CA" to "ca",
            "MX" to "com.mx", "BR" to "com.br", "AU" to "com.au", "JP" to "co.jp", "IN" to "in", "SG" to "sg",
            "AE" to "ae", "SA" to "sa", "EG" to "eg", "ZA" to "co.za"
        )
    }
}
