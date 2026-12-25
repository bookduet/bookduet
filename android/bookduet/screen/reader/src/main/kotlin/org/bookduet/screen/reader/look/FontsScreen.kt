package org.bookduet.screen.reader.look

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.bookduet.screen.reader.R
import org.bookduet.screen.reader.nameOf
import org.bookduet.ui.GoRow
import org.bookduet.ui.IconAction
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** H9: each font shows what it looks like. */
@Composable
internal fun FontsScreen(
    fonts: List<PageFont>,
    chosen: PageFont,
    family: (PageFont) -> FontFamily,
    onChoose: (PageFont) -> Unit,
    onRemove: (PageFont) -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit
) {
    Page("H9", stringResource(R.string.font), onBack) {
        items(fonts.size) { index ->
            val font = fonts[index]
            Row(
                Modifier.fillMaxWidth().selectable(font == chosen, role = Role.RadioButton) { onChoose(font) }
                    .heightIn(min = 64.dp).padding(horizontal = Side, vertical = 10.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically
            ) {
                RadioButton(font == chosen, null)
                Column(Modifier.weight(1f)) {
                    SoftText(nameOf(font))
                    Text(
                        stringResource(R.string.font_sample),
                        fontFamily = family(font),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (font.kind is PageFont.Kind.Own) {
                    IconAction(
                        UiR.drawable.ic_close,
                        stringResource(R.string.remove_named, nameOf(font)),
                        { onRemove(font) }
                    )
                }
            }
        }
        item {
            GoRow(
                stringResource(R.string.add_font),
                onAdd,
                text = stringResource(R.string.from_file),
                icon = UiR.drawable.ic_add
            )
        }
    }
}
