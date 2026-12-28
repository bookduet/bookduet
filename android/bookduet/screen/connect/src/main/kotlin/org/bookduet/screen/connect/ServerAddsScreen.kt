package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.ui.Card
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** Opened from every place that needs our server, so that the reader finds the same answer everywhere. */
@Composable
internal fun ServerAddsScreen(open: (String) -> Unit, go: (To) -> Unit, onBack: () -> Unit) =
    Page("I19", stringResource(R.string.server_adds), onBack) {
        item { Note(stringResource(R.string.server_adds_about)) }
        item {
            PlainRow(
                stringResource(R.string.adds_sites),
                text = stringResource(R.string.adds_sites_text),
                icon = UiR.drawable.ic_star
            )
            PlainRow(
                stringResource(R.string.adds_library),
                text = stringResource(R.string.adds_library_text),
                icon = UiR.drawable.ic_library
            )
            PlainRow(
                stringResource(R.string.adds_lists),
                text = stringResource(R.string.adds_lists_text),
                icon = UiR.drawable.ic_award
            )
            PlainRow(
                stringResource(R.string.adds_suggestions),
                text = stringResource(R.string.adds_suggestions_text),
                icon = UiR.drawable.ic_discover
            )
            PlainRow(stringResource(R.string.adds_places), icon = UiR.drawable.ic_phone)
        }
        item {
            Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                Card {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.books_stay), style = MaterialTheme.typography.titleSmall)
                        SoftText(stringResource(R.string.books_stay_text))
                    }
                }
                MainButton(stringResource(R.string.set_one_up), { open(HowToRunOne) })
                LinkText(stringResource(R.string.have_one), { go(To.AddSource) })
            }
        }
    }

private const val HowToRunOne = "https://github.com/bookduet/bookduet/blob/main/docs/bookduet/GUIDE.md#run-the-server"
