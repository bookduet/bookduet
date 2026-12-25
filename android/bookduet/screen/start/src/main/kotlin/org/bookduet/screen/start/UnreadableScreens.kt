package org.bookduet.screen.start

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.store.Refused
import org.bookduet.store.Refused.Why
import org.bookduet.ui.GoRow
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

@get:StringRes
internal val Why.text: Int
    get() = when (this) {
        Why.ProtectedByAmazon -> R.string.why_amazon
        Why.ProtectedByAdobe -> R.string.why_adobe
        Why.Protected -> R.string.why_protected
        Why.Damaged -> R.string.why_damaged
    }

@get:DrawableRes
internal val Why.icon: Int get() = if (this == Why.Damaged) UiR.drawable.ic_alert else UiR.drawable.ic_lock

/** [files] is null until the database has answered. */
@Composable
fun UnreadableFilesScreen(files: List<Refused>?, onOpen: (Refused) -> Unit, onBack: () -> Unit) {
    Page("A4", stringResource(R.string.unreadable), onBack) {
        items(files.orEmpty(), key = { "${it.source} ${it.key}" }) { file ->
            GoRow(file.name, { onOpen(file) }, text = stringResource(file.why.text), icon = file.why.icon)
        }
        item {
            if (files != null) {
                Note(stringResource(if (files.isEmpty()) R.string.unreadable_none else R.string.unreadable_note))
            }
        }
    }
}

/** What the reader may do with a locked file: the app or the site it does open in. */
private enum class Opener(
    @param:StringRes val about: Int,
    @param:StringRes val action: Int,
    vararg val addresses: String
) {
    Kindle(R.string.about_kindle, R.string.open_kindle, "kindle://home", "https://read.amazon.com/"),
    Audible(R.string.about_audible, R.string.open_audible, "https://www.audible.com/library"),
    Adobe(
        R.string.about_adobe,
        R.string.open_adobe,
        "https://www.adobe.com/solutions/ebook/digital-editions/download.html"
    )
}

private val Refused.format get() = name.substringAfterLast('.').uppercase()

private val Refused.opener
    get() = when (why) {
        Why.ProtectedByAmazon -> if (format.startsWith("AA")) Opener.Audible else Opener.Kindle
        Why.ProtectedByAdobe -> Opener.Adobe
        Why.Protected, Why.Damaged -> null
    }

/** [open] is true when the phone could open an address. */
@Composable
fun ProtectedFileScreen(file: Refused, open: (String) -> Boolean, onFind: () -> Unit, onBack: () -> Unit) {
    val opener = file.opener
    Page("B6", stringResource(R.string.unreadable_one), onBack) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(Side, 24.dp),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterHorizontally
            ) {
                Icon(
                    painterResource(file.why.icon),
                    null,
                    Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    stringResource(file.why.text),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                SoftText(file.name, textAlign = TextAlign.Center)
                val about =
                    opener?.about ?: if (file.why == Why.Damaged) R.string.about_damaged else R.string.about_protected
                SoftText(stringResource(about, file.format), textAlign = TextAlign.Center)
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = MostWide).padding(horizontal = Side),
                Arrangement.spacedBy(8.dp)
            ) {
                if (opener != null) MainButton(stringResource(opener.action), {
                    val _ = opener.addresses.any(open)
                })
                SoftButton(stringResource(R.string.find_elsewhere), onFind)
            }
        }
    }
}
