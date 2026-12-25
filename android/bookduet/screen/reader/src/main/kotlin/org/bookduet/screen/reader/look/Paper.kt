// A table of colours: the numbers are the content.
@file:Suppress("MagicNumber")

package org.bookduet.screen.reader.look

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.bookduet.library.PageColours

/** The colours of a page and its text, and of what is written below it. */
data class Paper(val ground: Color, val ink: Color, val soft: Color) {
    val dark: Boolean get() = ground.isDark()
}

private const val Half = 0.5f

fun Color.isDark(): Boolean = luminance() < Half

private val White = Paper(Color(0xFFFFFFFF), Color(0xFF17201F), Color(0xFF5F6A68))
private val Sepia = Paper(Color(0xFFF5EBD8), Color(0xFF40331F), Color(0xFF766649))
private val Dark = Paper(Color(0xFF121716), Color(0xFFD3DAD8), Color(0xFF98A4A1))
private val Black = Paper(Color(0xFF000000), Color(0xFFB9C1BF), Color(0xFF8B9593))

/** [PageColours.LikeApp] is of the colour of the app's own pages, [app]. */
fun paperOf(choice: PageColours, app: Color): Paper = when (choice) {
    PageColours.LikeApp -> (if (app.isDark()) Dark else White).copy(ground = app)
    PageColours.White -> White
    PageColours.Sepia -> Sepia
    PageColours.Dark -> Dark
    PageColours.Black -> Black
}

/** The colours of the page on the app's own pages as they are now. */
@Composable
fun Papers.now(): PageColours = on(MaterialTheme.colorScheme.surface)

@Composable
fun PageColours.paper(): Paper = paperOf(this, MaterialTheme.colorScheme.surface)

/** Highlights: the drawings' teal, amber, pink and blue, clear on every paper. The number is `Mark.colour`. */
val Markers = listOf(Color(0xFF2FA598), Color(0xFFE0A030), Color(0xFFD9608F), Color(0xFF5B8DEF))

/** As the page writes it. */
internal fun Color.asWritten(): String = "#%06x".format(toArgb() and 0xFFFFFF)
