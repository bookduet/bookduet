package org.bookduet.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** The bar with the four tabs, for a tab that needs its place for a while, as when books are ticked. */
@Stable
class Bar {
    var covered by mutableStateOf(false)
        internal set
}

val LocalBar = staticCompositionLocalOf { Bar() }

/** Hides the bar while this is on the screen. */
@Composable
fun CoverBar() {
    val bar = LocalBar.current
    DisposableEffect(bar) {
        bar.covered = true
        onDispose { bar.covered = false }
    }
}
