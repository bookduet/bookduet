package org.bookduet.screen.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import org.bookduet.library.Country
import org.bookduet.library.ShopSite
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.bookduet.shops.ShopsWith
import org.bookduet.store.Other
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.dayText

/** D2 */
@Composable
internal fun ElsewhereScreen(state: ElsewhereState, today: LocalDate, taps: ElsewhereTaps) {
    val other = state.other
    val shops = state.shops
    Page("D2", stringResource(R.string.not_in_library), taps.onBack) {
        item { Head(other.title, byline(other), other.cover, state.rating, taps.rating) }
        if (state.yours != null) {
            item {
                GoRow(stringResource(R.string.in_library), taps.onYours, icon = UiR.drawable.ic_library)
            }
        }
        if (state.free.any) {
            item {
                GoRow(
                    stringResource(R.string.read_free),
                    taps.onFree,
                    text = (state.free.texts + state.free.readings).map { it.library.name }.distinct().joinToString(
                        ", "
                    ),
                    icon = UiR.drawable.ic_book
                )
            }
        }
        item {
            Heading(stringResource(R.string.book)) { LinkText(Country.nameOf(state.country), taps.onCountry) }
        }
        offers(shops.books, other, taps.onOffer)
        if (shops.busy && shops.books.isEmpty() && shops.audiobooks.isEmpty()) {
            item { Busy() }
        } else if (shops.books.isEmpty()) {
            item { Note(stringResource(R.string.no_shop)) }
        }
        if (shops.audiobooks.isNotEmpty()) item { Heading(stringResource(R.string.audiobook)) }
        offers(shops.audiobooks, other, taps.onOffer)
        item { AboutPrices(shops, today, taps) }
        item {
            ActionRow(
                stringResource(if (state.listed) R.string.on_my_list else R.string.add_to_my_list),
                { taps.onListed(!state.listed) },
                icon = if (state.listed) UiR.drawable.ic_check else UiR.drawable.ic_add
            )
            ActionRow(stringResource(R.string.about_book), taps.onAbout, icon = UiR.drawable.ic_info)
        }
    }
}

private fun LazyListScope.offers(all: List<Offer>, book: Other, onOffer: (Offer) -> Unit) = items(all) { offer ->
    ActionRow(
        // A shop may have it under another title, or only with other books.
        listOfNotNull(offer.name, offer.title?.takeIf { it != book.title }).joinToString(", "),
        { onOffer(offer) },
        text = rightsText(offer),
        icon = UiR.drawable.ic_shop
    ) { LinkText(offer.price ?: stringResource(R.string.open), { onOffer(offer) }) }
}

/** What one really gets for the money. */
@Composable
private fun rightsText(offer: Offer): String = when (offer.rights) {
    Rights.Kept -> stringResource(R.string.rights_kept)
    Rights.KeptIfUnprotected -> stringResource(R.string.rights_unprotected)
    Rights.TheirAppOnly -> stringResource(
        R.string.rights_app,
        ShopSite.entries.find { it.title == offer.name }?.app ?: offer.name
    )
}

/** Without a server, or while it is silent: what that means for what is shown, and what to do about it. */
@Composable
private fun AboutPrices(shops: ShopsWith, today: LocalDate, taps: ElsewhereTaps) {
    if (!shops.there) {
        Note(stringResource(R.string.prices_need_server))
        LinkText(stringResource(R.string.server_adds), taps.onServer, Modifier.padding(start = 8.dp))
    } else if (shops.failed) {
        val old = shops.since?.let { stringResource(R.string.prices_from, dayText(it, today)) }
        Note(listOfNotNull(stringResource(R.string.server_silent), old).joinToString(" "))
        LinkText(stringResource(R.string.try_again), taps.onAgain, Modifier.padding(start = 8.dp))
    }
}

/** "Roger Zelazny, Chronicles of Amber 5" */
@Composable
private fun byline(other: Other): String {
    val series = other.series ?: return other.author
    val number = other.seriesNumber
    val part = if (number == null) {
        series
    } else {
        stringResource(R.string.part_of, series, NumberFormat.getInstance().format(number))
    }
    return listOf(other.author, part).filter { it.isNotBlank() }.joinToString(", ")
}

@Composable
internal fun Busy() = Column(Modifier.fillMaxWidth().padding(24.dp)) {
    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
}
