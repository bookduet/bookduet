package org.bookduet.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class SchemesTest {

    /** 4.5 to 1 is what WCAG asks of text. */
    @Test
    fun `text can be read in every look and accent`() = forEachScheme { name, scheme ->
        val pairs = with(scheme) {
            mapOf(
                "ink on page" to (onSurface to surface),
                "ink on sheet" to (onSurface to surfaceContainerLow),
                "soft on page" to (onSurfaceVariant to surface),
                "soft on sheet" to (onSurfaceVariant to surfaceContainerLow),
                "soft on field" to (onSurfaceVariant to surfaceContainerHigh),
                "soft on sheet's field" to (onSurfaceVariant to surfaceContainerHighest),
                "accent on page" to (primary to surface),
                "accent on sheet" to (primary to surfaceContainerLow),
                "accent on field" to (primary to surfaceContainerHigh),
                "message" to (inverseOnSurface to inverseSurface),
                "undo in a message" to (inversePrimary to inverseSurface),
                "ink on tint" to (onSurface to secondaryContainer),
                "accent on tint" to (onPrimaryContainer to primaryContainer),
                "text on accent" to (onPrimary to primary),
                "error on page" to (error to surface),
                "error on its tint" to (onErrorContainer to errorContainer)
            )
        }
        pairs.forEach { (what, colours) ->
            assertWithMessage("$name: $what").that(contrast(colours.first, colours.second)).isAtLeast(4.5f)
        }
    }

    /** 3 to 1 is what WCAG asks of a drawing. */
    @Test
    fun `stars can be seen in every look`() = forEachScheme { name, scheme ->
        assertWithMessage(name).that(contrast(scheme.tertiary, scheme.surface)).isAtLeast(3f)
    }

    private fun forEachScheme(check: (String, ColorScheme) -> Unit) = Accent.entries.forEach { accent ->
        check("$accent dark", schemeOf(dark = true, accent))
        check("$accent true black", schemeOf(dark = true, accent, trueBlack = true))
        check("$accent light", schemeOf(dark = false, accent))
    }

    private fun contrast(one: Color, other: Color): Float {
        val (dark, light) = listOf(one.luminance(), other.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
