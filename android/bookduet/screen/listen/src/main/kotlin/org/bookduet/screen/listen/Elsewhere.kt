package org.bookduet.screen.listen

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.bookduet.library.Country
import org.bookduet.library.FreeBook
import org.bookduet.library.minutes
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.bookduet.shops.cheapest
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR
import org.bookduet.ui.dayText

/** Of the audiobooks elsewhere, those that the reader asked to see all of. */
internal class Elsewhere(readings: MutableState<Boolean>, rated: MutableState<Boolean>, shops: MutableState<Boolean>) {
    var readings by readings
    var rated by rated
    var shops by shops
}

@Composable
internal fun rememberElsewhere(): Elsewhere {
    val readings = rememberSaveable { mutableStateOf(false) }
    val rated = rememberSaveable { mutableStateOf(false) }
    val shops = rememberSaveable { mutableStateOf(false) }
    return remember { Elsewhere(readings, rated, shops) }
}

/** The audiobooks that aren't the reader's: those for free, then those in shops. */
internal fun LazyListScope.elsewhere(look: NarratorsLook, all: Elsewhere, taps: NarratorsTaps) {
    readings(look.free, all.readings, { all.readings = true }, taps)
    if (look.inShops.isEmpty() && look.shops.isEmpty()) return
    item { ShopsHeading(look, taps) }
    rated(look.inShops, all.rated, { all.rated = true }, taps)
    shops(look, all.shops, { all.shops = true }, taps)
    look.pricesFrom?.let { item { Note(stringResource(R.string.prices_from, dayText(it, look.today))) } }
}

/** The first of [free], and the others once the reader asks for [all]. */
private fun LazyListScope.readings(free: List<FreeBook>, all: Boolean, onAll: () -> Unit, taps: NarratorsTaps) {
    if (free.isEmpty()) return
    item { Heading(stringResource(R.string.free_audiobook)) }
    val shown = if (all) free else free.atFirst(AtFirst)
    items(shown.size) { index ->
        val reading = shown[index]
        val name = reading.library.name
        ActionRow(
            if (index == 0) name else stringResource(R.string.another_reading, name),
            { taps.get(reading) },
            text = reading.minutes?.let { lengthText(it) },
            icon = UiR.drawable.ic_headphones
        ) { LinkText(stringResource(R.string.get), { taps.get(reading) }) }
    }
    moreReadings(free.size - shown.size, onAll)
}

private fun LazyListScope.moreReadings(rest: Int, onAll: () -> Unit) {
    if (rest == 0) return
    item { GoRow(pluralStringResource(R.plurals.more_readings, rest, rest), onAll, icon = UiR.drawable.ic_headphones) }
}

/** The first [some]. One more row for one more would save nothing. */
private fun <T> List<T>.atFirst(some: Int) = if (size <= some + 1) this else take(some)

/** Nothing that costs nothing stands above it. */
private val NarratorsLook.shopsFirst get() = yours.isEmpty() && free.isEmpty()

@Composable
private fun ShopsHeading(look: NarratorsLook, taps: NarratorsTaps) =
    Heading(stringResource(if (look.shopsFirst) R.string.audiobook else R.string.in_shops)) {
        LinkText(Country.nameOf(look.country), taps::country)
    }

/** The first of what readers have rated, and the others once the reader asks for [all]. */
private fun LazyListScope.rated(
    some: List<NarratorsLook.InShop>,
    all: Boolean,
    onAll: () -> Unit,
    taps: NarratorsTaps
) {
    val shown = if (all) some else some.atFirst(AtFirst)
    items(shown.size) { index ->
        val one = shown[index]
        ActionRow(
            one.narrator,
            { taps.shop(one.offer) },
            text = whereText(one.minutes, one.offer.name),
            icon = UiR.drawable.ic_shop,
            below = { NarrationBadge(one.score) }
        ) { LinkText(stringResource(R.string.buy), { taps.shop(one.offer) }) }
    }
    moreReadings(some.size - shown.size, onAll)
}

/** What costs money is folded to one row when there is something without. */
private fun LazyListScope.shops(look: NarratorsLook, all: Boolean, onAll: () -> Unit, taps: NarratorsTaps) {
    val shown = if (all) look.shops else look.shops.atFirst(if (look.shopsFirst) AtFirst else 0)
    items(shown.size) { ShopRow(shown[it], taps) }
    val rest = look.shops.drop(shown.size)
    if (rest.isNotEmpty()) item { MoreShops(rest, isRest = shown.isNotEmpty(), onAll) }
}

@Composable
private fun ShopRow(offer: Offer, taps: NarratorsTaps) = ActionRow(
    offer.name,
    { taps.shop(offer) },
    text = stringResource(
        when (offer.rights) {
            Rights.Kept -> R.string.rights_kept
            Rights.KeptIfUnprotected -> R.string.rights_unprotected
            Rights.TheirAppOnly -> R.string.rights_their_app
        }
    ),
    icon = UiR.drawable.ic_shop
) { LinkText(offer.price ?: stringResource(R.string.look), { taps.shop(offer) }) }

@Composable
private fun MoreShops(shops: List<Offer>, isRest: Boolean, onAll: () -> Unit) {
    val price = shops.cheapest()
    GoRow(
        pluralStringResource(if (isRest) R.plurals.more_shops else R.plurals.shops, shops.size, shops.size),
        onAll,
        text = if (price == null) {
            shops.joinToString(", ") { it.name }
        } else {
            stringResource(R.string.from_price, price)
        },
        icon = UiR.drawable.ic_shop
    )
}

/** How many shops, or readings, one sees before asking for the others. */
private const val AtFirst = 2
