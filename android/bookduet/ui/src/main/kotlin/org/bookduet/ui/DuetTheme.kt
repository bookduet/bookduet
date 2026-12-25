package org.bookduet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val DuetShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val DuetTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

/** Screens read [MaterialTheme] and nothing else, so a new look or accent touches no screen. */
@Composable
fun DuetTheme(
    look: Look = Look.Dark,
    accent: Accent = Accent.Pine,
    trueBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val scheme = schemeOf(look.isDark(), accent, trueBlack)
    MaterialTheme(scheme, shapes = DuetShapes, typography = DuetTypography, content = content)
}

/** Whether the page is dark now, for what lies outside the theme such as the system bars. */
@Composable
fun Look.isDark(): Boolean = when (this) {
    Look.Dark -> true
    Look.Light -> false
    Look.LikePhone -> isSystemInDarkTheme()
}
