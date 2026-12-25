package org.bookduet.screen.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.ui.Card
import org.bookduet.ui.LinkText
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText

/** What is missing here without our server, or while it is silent, and what the reader can do about it. */
@Composable
internal fun ServerNote(
    there: Boolean,
    failed: Boolean,
    since: Long?,
    today: LocalDate,
    go: (To) -> Unit,
    onAgain: () -> Unit
) {
    // While it is being asked, what is old needs no excuse yet.
    if (there && !failed) return
    val old = since?.let { stringResource(R.string.from_day, dayText(it, today)) }
    Card(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            SoftText(
                listOfNotNull(
                    stringResource(if (there) R.string.server_silent else R.string.no_server),
                    old
                ).joinToString(" ")
            )
            if (there) {
                LinkText(stringResource(R.string.try_again), onAgain, Modifier.align(Alignment.End))
            } else {
                LinkText(stringResource(R.string.add_server), { go(To.AddSource) }, Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
internal fun Waiting(modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(32.dp)) {
    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
}
