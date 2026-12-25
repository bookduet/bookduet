package org.bookduet.screen.taste

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.text.NumberFormat
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Country
import org.bookduet.library.Settings
import org.bookduet.library.ShopSite
import org.bookduet.library.choice
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.ValueRow

private val Remind = choice("amazon.remind", true)

@Inject
class AmazonModel(country: Country, private val settings: Settings, private val reminder: AmazonReminder) :
    ViewModel() {
    /** The site of the reader's country, or the one they chose for this shop. */
    val amazon: StateFlow<String> = country.of(ShopSite.Amazon.id).map(ShopSite.Amazon::siteIn)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), ShopSite.Amazon.siteIn(country.ofPhone()))

    /** Where one asks for one's data. It needs a sign-in, which stays in the browser. */
    val page get() = "https://www.${amazon.value}/hz/privacy-central/data-requests/preview.html"

    val remind: StateFlow<Boolean> =
        settings.of(Remind).stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), Remind.atFirst)

    /** [allowed] is whether Android lets the app show it. */
    fun remind(on: Boolean, allowed: Boolean) {
        viewModelScope.launch { settings.set(Remind, on && allowed) }
        if (on && allowed) reminder.inThreeDays() else reminder.stop()
    }

    /** The file is here: nothing to remind of. */
    fun came() = reminder.stop()
}

/** What one can do on G7. */
interface AmazonActions {
    fun chooseAmazon()
    fun remind(on: Boolean)
    fun openPage()
    fun pickFile()
    fun back()
}

@Composable
fun AmazonScreen(amazon: String, remind: Boolean, work: Work, does: AmazonActions) {
    Page(
        "G7",
        stringResource(R.string.amazon_title),
        does::back,
        bottom = {
            WorkNote(work)
            MainButton(stringResource(R.string.amazon_open), does::openPage)
            SoftButton(stringResource(R.string.amazon_have), does::pickFile, enabled = !work.busy)
        }
    ) {
        item { Note(stringResource(R.string.amazon_about)) }
        item {
            Step(1, R.string.amazon_ask, R.string.amazon_ask_text)
            Step(2, R.string.amazon_confirm, R.string.amazon_confirm_text)
            Step(3, R.string.amazon_wait, R.string.amazon_wait_text)
            Step(4, R.string.amazon_choose, R.string.amazon_choose_text)
        }
        item {
            ValueRow(stringResource(R.string.amazon_yours), amazon, does::chooseAmazon)
            SwitchRow(stringResource(R.string.amazon_remind), remind, does::remind)
            Note(stringResource(R.string.amazon_clippings))
        }
    }
}

@Composable
private fun Step(number: Int, title: Int, text: Int) = PlainRow(
    stringResource(title),
    text = stringResource(text),
    start = {
        Box(
            Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                NumberFormat.getInstance().format(number),
                // In large text its line is higher than the circle.
                Modifier.wrapContentSize(unbounded = true),
                MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
)
