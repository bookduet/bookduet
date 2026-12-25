package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.bookduet.nav.To
import org.bookduet.sources.SourceKind
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR

@Composable
internal fun AddSourceScreen(kinds: Set<SourceKind>, go: (To) -> Unit, onBack: () -> Unit) {
    val servers = servers(kinds)
    Page("I2", stringResource(R.string.add_source), onBack) {
        item { Heading(stringResource(R.string.my_server)) }
        items(servers.size) { index ->
            val together = servers[index]
            val first = together.first()
            GoRow(nameOf(together), {
                go(To.SignIn(first.id))
            }, text = stringResource(first.shown.about), icon = first.shown.icon)
        }
        item {
            Heading(stringResource(R.string.without_server))
            GoRow(stringResource(R.string.folder_on_phone), { go(To.PhoneFolders) }, icon = UiR.drawable.ic_folder)
            GoRow(stringResource(R.string.shops_and_free), {
                go(To.Shops)
            }, text = stringResource(R.string.shops_and_free_text), icon = UiR.drawable.ic_shop)
        }
    }
}
