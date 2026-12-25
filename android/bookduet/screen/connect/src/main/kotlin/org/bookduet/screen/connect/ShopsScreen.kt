package org.bookduet.screen.connect

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.bookduet.library.Country
import org.bookduet.nav.To
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.SwitchRow

@Composable
internal fun ShopsScreen(
    view: ShopsView,
    onTurn: (String, Boolean) -> Unit,
    onAgain: () -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) = Page("I11", stringResource(R.string.shops_and_free), onBack) {
    item {
        PlainRow(
            Country.nameOf(view.country),
            Modifier.clickable { go(To.Country) },
            icon = UiR.drawable.ic_globe
        ) { LinkText(stringResource(R.string.change), { go(To.Country) }) }
        Heading(stringResource(R.string.free_books))
    }
    items(view.free.size, key = { view.free[it].kind.id }) { index ->
        val (kind, on) = view.free[index]
        SwitchRow(
            stringResource(kind.shown.name),
            on,
            { onTurn(kind.id, it) },
            text = stringResource(kind.shown.about),
            icon = kind.shown.icon
        )
    }
    item {
        Heading(stringResource(R.string.shops))
        ServerNeeded(view.server, R.string.shops_no_server, onAgain, go)
    }
    items(view.shops.size, key = { view.shops[it].id }) { index ->
        val shop = view.shops[index]
        val elsewhere = shop.elsewhere.joinToString(", ", transform = Country::nameOf).ifEmpty { null }
        GoRow(
            shop.name,
            { go(To.Shop(shop.id)) },
            text = if (shop.on) elsewhere else stringResource(R.string.turned_off),
            icon = UiR.drawable.ic_shop
        )
    }
}
