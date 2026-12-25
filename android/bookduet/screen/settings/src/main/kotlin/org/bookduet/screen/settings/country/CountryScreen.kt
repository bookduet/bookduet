package org.bookduet.screen.settings.country

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.util.Locale
import org.bookduet.library.Country
import org.bookduet.nav.To
import org.bookduet.screen.settings.R
import org.bookduet.ui.ChoiceSheet
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SearchField
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.ValueRow

private enum class Asked { Language, Country }

@Composable
fun CountryScreen(
    now: CountryNow,
    onLanguage: (Locale?) -> Unit,
    onCountry: (String?) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    var asked by rememberSaveable { mutableStateOf<Asked?>(null) }
    val country = now.chosen ?: now.phones
    Page("H6", stringResource(R.string.country), onBack) {
        item { Heading(stringResource(R.string.country_app)) }
        item {
            ValueRow(stringResource(R.string.country_language), now.language.ownName(), { asked = Asked.Language })
        }
        item { Heading(stringResource(R.string.country_shops)) }
        item {
            val from = if (now.chosen == null) R.string.country_from_phone else R.string.country_chosen
            PlainRow(
                Country.nameOf(country),
                Modifier.clickable { asked = Asked.Country },
                stringResource(from),
                UiR.drawable.ic_globe
            ) { LinkText(stringResource(R.string.country_change), { asked = Asked.Country }) }
            Note(stringResource(R.string.country_about))
        }
        if (now.shops.isNotEmpty()) {
            item { Heading(stringResource(R.string.country_shop)) }
            items(
                now.shops,
                key = { "${it.shop} ${it.name}" }
            ) { ValueRow(it.name, it.text(), { go(To.Shop(it.shop)) }) }
        }
    }
    when (asked) {
        Asked.Language -> LanguageSheet(now, onLanguage, onClose = { asked = null })
        Asked.Country -> CountrySheet(now.phones, now.chosen, onCountry, onClose = { asked = null })
        null -> Unit
    }
}

data class CountryNow(
    val language: Locale,
    /** Null while the app follows the phone. */
    val chosenLanguage: Locale?,
    val languages: List<Locale>,
    val phones: String,
    val chosen: String?,
    val shops: List<ShopCountry>
)

@Composable
private fun ShopCountry.text(): String {
    val where = if (same) stringResource(R.string.country_same) else Country.nameOf(country)
    val what = site ?: Country.currencyOf(country) ?: return where
    return stringResource(R.string.country_and, where, what)
}

@Composable
private fun LanguageSheet(now: CountryNow, onLanguage: (Locale?) -> Unit, onClose: () -> Unit) = ChoiceSheet(
    stringResource(R.string.country_language),
    listOf(null) + now.languages,
    now.chosenLanguage,
    { it?.ownName() ?: stringResource(R.string.country_language_phone) },
    onLanguage,
    onClose
)

/** Every country, so with a field to search. The phone's own comes first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountrySheet(phones: String, chosen: String?, onChoose: (String?) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val all = remember { Country.all() }
    val found = remember(text) { all.filter { Country.nameOf(it).contains(text.trim(), ignoreCase = true) } }
    fun choose(country: String?) {
        onChoose(country)
        onClose()
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetContent("H13", stringResource(R.string.country_shops)) {
            SearchField(text, stringResource(R.string.country_find), { text = it }, Modifier.padding(horizontal = Side))
            LazyColumn {
                if (text.isBlank()) {
                    item {
                        val name = Country.nameOf(phones)
                        RadioRow(
                            name,
                            chosen == null,
                            { choose(null) },
                            text = stringResource(R.string.country_from_phone)
                        )
                    }
                }
                items(found, key = { it }) { RadioRow(Country.nameOf(it), chosen == it, { choose(it) }) }
            }
        }
    }
}
