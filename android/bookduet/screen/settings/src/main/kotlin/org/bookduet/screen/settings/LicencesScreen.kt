package org.bookduet.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.bookduet.ui.ListRow
import org.bookduet.ui.SoftText
import org.bookduet.ui.TopBar
import org.bookduet.ui.besideCutoutAndBars

@Composable
fun LicencesScreen(components: List<Component>, onOpen: (Component) -> Unit, onBack: () -> Unit) {
    Column {
        TopBar(stringResource(R.string.about_licences), onBack)
        LazyColumn(Modifier.besideCutoutAndBars()) {
            items(components, key = { it.id }) { component ->
                val about = listOfNotNull(component.author) + component.licences.map { it.name }
                ListRow(component.name, text = about.joinToString(" · "), onClick = { onOpen(component) })
            }
        }
    }
}

/** The full text of each licence of one component. */
@Composable
fun LicenceScreen(component: Component, onBack: () -> Unit) {
    Column {
        TopBar(component.name, onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).besideCutoutAndBars().padding(horizontal = 20.dp)) {
            component.licences.forEach { licence ->
                Text(licence.name, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                SoftText(licence.text, Modifier.padding(bottom = 24.dp))
            }
        }
    }
}
