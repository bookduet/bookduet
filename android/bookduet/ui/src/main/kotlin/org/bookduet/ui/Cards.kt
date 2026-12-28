package org.bookduet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator({
        fraction
    }, modifier.fillMaxWidth().heightIn(min = 3.dp), gapSize = 0.dp, drawStopIndicator = {})
}

/** A box around what belongs together. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        MaterialTheme.shapes.medium,
        MaterialTheme.colorScheme.surfaceContainerHigh,
        content = content
    )
}

/** Something the app could do, with the [answers] one can give. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Offer(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    answers: @Composable () -> Unit
) = Card(modifier) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        SoftText(text, Modifier.padding(top = 4.dp, end = 8.dp))
        FlowRow(Modifier.align(Alignment.End)) { answers() }
    }
}
