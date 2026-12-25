package org.bookduet.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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
