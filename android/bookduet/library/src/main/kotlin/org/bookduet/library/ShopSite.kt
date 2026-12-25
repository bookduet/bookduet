package org.bookduet.library

/**
 * A shop that has a site for each country, and no single one for the world. Our server names it by [shop], and may
 * count two such sites as one shop. Prices, ratings and links are those of one site.
 */
enum class ShopSite(val id: String, val shop: String, val title: String, private val sites: Map<String, String>) {
    Amazon(
        "amazon",
        "amazon-shop",
        "Amazon",
        sites(
            "amazon",
            "US com, GB co.uk, IE ie, DE de, FR fr, IT it, ES es, NL nl, SE se, PL pl, BE com.be, TR com.tr, CA ca, " +
                "MX com.mx, BR com.br, AU com.au, JP co.jp, IN in, AE ae, SA sa, EG eg, SG sg, ZA co.za"
        )
    ),
    Audible(
        "audible",
        "amazon-shop",
        "Audible",
        sites("audible", "US com, GB co.uk, DE de, FR fr, IT it, ES es, CA ca, AU com.au, JP co.jp, IN in, BR com.br")
    );

    val countries: Set<String> get() = sites.keys

    /** "amazon.co.uk". A country without one uses the American site, as the shop itself says. */
    fun siteIn(country: String): String = sites[country] ?: sites.getValue("US")
}

private fun sites(name: String, endings: String): Map<String, String> =
    endings.split(", ").associate { it.substringBefore(' ') to "$name.${it.substringAfter(' ')}" }
