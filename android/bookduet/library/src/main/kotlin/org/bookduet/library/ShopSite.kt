package org.bookduet.library

import java.net.URLEncoder

/**
 * A shop that has a site for each country, and no single one for the world. Our server names it by [shop], and may
 * count two such sites as one shop. What it sells opens in its [app]. Prices, ratings and links are those of one site.
 */
enum class ShopSite(val shop: String, val app: String, private val search: String, endings: String) {
    Amazon(
        "amazon-shop",
        "Kindle",
        "s?i=digital-text&k=",
        "US com, GB co.uk, IE ie, DE de, FR fr, IT it, ES es, NL nl, SE se, PL pl, BE com.be, TR com.tr, CA ca, " +
            "MX com.mx, BR com.br, AU com.au, JP co.jp, IN in, AE ae, SA sa, EG eg, SG sg, ZA co.za"
    ),
    Audible(
        "amazon-shop",
        "Audible",
        "search?keywords=",
        "US com, GB co.uk, DE de, FR fr, IT it, ES es, CA ca, AU com.au, JP co.jp, IN in, BR com.br"
    );

    val title = name
    val id = name.lowercase()

    /** "amazon.co.uk", by country. */
    private val sites = endings.split(", ").associate { it.substringBefore(' ') to "$id.${it.substringAfter(' ')}" }

    val countries: Set<String> get() = sites.keys

    /** Where it lists what it has of [text]. */
    fun searchIn(country: String, text: String): String =
        "https://www.${siteIn(country)}/$search${URLEncoder.encode(text, "UTF-8")}"

    /** A country without one uses the American site, as the shop itself says. */
    fun siteIn(country: String): String = sites[country] ?: sites.getValue("US")
}
