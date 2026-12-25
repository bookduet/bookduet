// A table of colours: the numbers are the content.
@file:Suppress("MagicNumber")

package org.bookduet.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** The app's look: dark unless the reader chooses otherwise. */
enum class Look { Dark, Light, LikePhone }

/** The colour of what can be tapped, on dark and on light, each with a tint to put behind it. */
enum class Accent(
    internal val onDark: Color,
    internal val onDarkText: Color,
    internal val darkTint: Color,
    internal val onLight: Color,
    internal val lightTint: Color
) {
    Pine(Color(0xFF7CC7BD), Color(0xFF0E2422), Color(0xFF1D3330), Color(0xFF17635D), Color(0xFFE3F0EE)),
    Ink(Color(0xFF9DB8E8), Color(0xFF111B33), Color(0xFF232C42), Color(0xFF2F4F9E), Color(0xFFE6ECFA)),
    Plum(Color(0xFFDCA3C6), Color(0xFF32112A), Color(0xFF3A2434), Color(0xFF8A3A72), Color(0xFFF7E6F1)),
    Clay(Color(0xFFE6AB8B), Color(0xFF34160A), Color(0xFF3B271E), Color(0xFF9A4522), Color(0xFFFAE9E1))
}

/** What stands for the accent where one chooses it. */
fun Accent.colour(dark: Boolean): Color = if (dark) onDark else onLight

/** The page of [look] as it is chosen: it shows a look that isn't on now. */
fun pageOf(dark: Boolean, trueBlack: Boolean = false): Color = when {
    !dark -> LightGround.page
    trueBlack -> BlackGround.page
    else -> DarkGround.page
}

/** The colours that no accent changes. */
@Suppress("LongParameterList")
private class Ground(
    val page: Color,
    val ink: Color,
    val soft: Color,
    val line: Color,
    val sheet: Color,
    val field: Color,
    val sheetField: Color,
    val track: Color,
    val star: Color,
    val bad: Color,
    val onBad: Color,
    val badTint: Color
)

private val DarkGround = Ground(
    page = Color(0xFF121716),
    ink = Color(0xFFE4E9E7),
    soft = Color(0xFF98A4A1),
    line = Color(0xFF2A3231),
    sheet = Color(0xFF1E2625),
    field = Color(0xFF1F2625),
    sheetField = Color(0xFF2A3432),
    track = Color(0xFF333D3B),
    star = Color(0xFFE0B15C),
    bad = Color(0xFFF0A294),
    onBad = Color(0xFF3A211D),
    badTint = Color(0xFF3A211D)
)

private val LightGround = Ground(
    page = Color.White,
    ink = Color(0xFF17201F),
    soft = Color(0xFF5F6A68),
    line = Color(0xFFE4E8E7),
    sheet = Color.White,
    field = Color(0xFFF1F4F3),
    sheetField = Color(0xFFF1F4F3),
    track = Color(0xFFDFE5E4),
    star = Color(0xFFB7791F),
    bad = Color(0xFFA63D2F),
    onBad = Color.White,
    badTint = Color(0xFFFBEAE7)
)

/** For screens that switch off where it is black. Sheets and fields stay above it. */
private val BlackGround = with(DarkGround) {
    Ground(
        Color.Black, ink, soft, line,
        Color(
            0xFF151B1A
        ),
        Color(0xFF171D1C), sheetField, track, star, bad, onBad, badTint
    )
}

internal fun schemeOf(dark: Boolean, accent: Accent, trueBlack: Boolean = false): ColorScheme = if (dark) {
    darkColorScheme().with(
        if (trueBlack) BlackGround else DarkGround,
        accent.onDark,
        accent.onDarkText,
        accent.darkTint,
        accent.onLight
    )
} else {
    lightColorScheme().with(LightGround, accent.onLight, Color.White, accent.lightTint, accent.onDark)
}

/** The drawings' colours under the names Material's own parts look for, so that no part needs colours of its own. */
private fun ColorScheme.with(ground: Ground, accent: Color, onAccent: Color, tint: Color, inverse: Color) = copy(
    primary = accent,
    onPrimary = onAccent,
    primaryContainer = tint,
    onPrimaryContainer = accent,
    inversePrimary = inverse,
    secondary = accent,
    onSecondary = onAccent,
    secondaryContainer = tint,
    onSecondaryContainer = accent,
    tertiary = ground.star,
    background = ground.page,
    onBackground = ground.ink,
    surface = ground.page,
    onSurface = ground.ink,
    surfaceVariant = ground.track,
    onSurfaceVariant = ground.soft,
    surfaceTint = ground.page,
    inverseSurface = ground.ink,
    inverseOnSurface = ground.page,
    error = ground.bad,
    onError = ground.onBad,
    errorContainer = ground.badTint,
    onErrorContainer = ground.bad,
    outline = ground.soft,
    outlineVariant = ground.line,
    surfaceContainerLowest = ground.page,
    surfaceContainerLow = ground.sheet,
    surfaceContainer = ground.sheet,
    surfaceContainerHigh = ground.field,
    surfaceContainerHighest = ground.sheetField
)
