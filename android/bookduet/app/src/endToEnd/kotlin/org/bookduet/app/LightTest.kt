// The tests are named by the letters of the drawings.
@file:Suppress("FunctionNaming")

package org.bookduet.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.isSpecified
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.bookduet.store.Setting
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * J: every built drawing in the light look, and whether its texts can be read there. It takes long, so it runs only
 * when asked: `./gradlew :bookduet:app:testDebugUnitTest -Plight --tests '*LightTest'`, or `'*LightTest.H'` for one
 * letter. On a phone: `connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.light=true`.
 */
@RunWith(AndroidJUnit4::class)
@Suppress("TooManyFunctions") // One for each letter.
class LightTest : Checks() {
    @Test fun A() = light('A')

    @Test fun B() = light('B')

    @Test fun C() = light('C')

    @Test fun D() = light('D')

    @Test fun E() = light('E')

    @Test fun F() = light('F')

    @Test fun G() = light('G')

    @Test fun H() = light('H')

    @Test fun I() = light('I')

    private fun light(letter: Char) {
        val asked = System.getProperty("light") ?: InstrumentationRegistry.getArguments().getString("light")
        assumeTrue("It takes long, and nobody asked for it", asked != null)
        Drawing.all.values.filter { it.code.first() == letter && (!it.page || OnPhone) }
            .forEach { drawing -> inApp(drawing.code, LightLook) { canBeRead(Area.drawing(drawing.code), it) } }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", "In light\n"))
    }

    private fun canBeRead(drawing: Drawing, app: Walker) {
        val labels = drawing.texts + drawing.switches.map { it.label } + drawing.choices.map { it.label }
        labels.distinct().mapNotNull { Area.shown(drawing.code, it) }.forEach { label ->
            if (app.find(drawing.code, Walker.has(label)) == null) return@forEach
            val text = app.app.onAllNodes(
                Walker.has(label) and IsLaidOut and isEnabled() and hasAnyAncestor(isNotEnabled()).not() and
                    hasAnyAncestor(hasTestTag("drawn:${drawing.code}")),
                useUnmergedTree = true
            )
            if (text.fetchSemanticsNodes(false).isEmpty()) return@forEach
            val (ink, page) = coloursOf(text[0]) ?: return@forEach
            val contrast = contrast(ink, page)
            if (contrast < needed(text[0])) {
                problems += "${drawing.code}: \"$label\" can hardly be read, %.1f to 1".format(contrast)
            }
        }
        val page = pageOf(pixelsOf(app.app.onAllNodes(isRoot())[0]))
        if (page.luminance() < Half) problems += "${drawing.code}: its page isn't light"
    }

    /** The colour of the letters and of what is behind most of them. Null when nothing of it is on the screen. */
    private fun coloursOf(text: SemanticsNodeInteraction): Pair<Color, Color>? {
        if (text.fetchSemanticsNode().boundsInRoot.size == Size.Zero) return null
        val pixels = pixelsOf(text)
        // Below the edge of a small screen there is only a see-through picture of it.
        val page = pageOf(pixels).takeIf { it.alpha > 0 } ?: return null
        val drawn = pixels.distinct().map(::Color).maxBy { contrast(it, page) }
        // Thin letters are blurred at their edges, so that no pixel need have their full colour.
        val meant = layoutOf(text)?.layoutInput?.style?.color?.takeIf { it.isSpecified }?.compositeOver(page)
        return listOfNotNull(drawn, meant).maxBy { contrast(it, page) } to page
    }

    private fun pixelsOf(what: SemanticsNodeInteraction): IntArray {
        val picture = what.captureToImage().asAndroidBitmap()
        return IntArray(picture.width * picture.height)
            .also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
    }

    private fun pageOf(pixels: IntArray) = Color(pixels.toList().groupingBy { it }.eachCount().maxBy { it.value }.key)

    private fun layoutOf(text: SemanticsNodeInteraction): TextLayoutResult? = mutableListOf<TextLayoutResult>().also {
        text.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(it)
    }.firstOrNull()

    /** What WCAG asks: 4.5 to 1, or 3 to 1 for large letters. */
    private fun needed(text: SemanticsNodeInteraction): Float {
        val size = layoutOf(text)?.layoutInput?.style?.fontSize ?: return OfText
        return if (size.isSpecified && size.value >= Large) OfLargeText else OfText
    }

    private fun contrast(one: Color, other: Color): Float {
        val (dark, light) = listOf(one.luminance(), other.luminance()).sorted()
        return (light + Glare) / (dark + Glare)
    }

    private companion object {
        val LightLook = World.Part { database.settings().put(Setting("look", "Light")) }
        val IsLaidOut = SemanticsMatcher("is a text") {
            SemanticsProperties.Text in it.config && SemanticsActions.GetTextLayoutResult in it.config
        }
        const val Half = 0.5f

        /** The light WCAG counts on every screen. */
        const val Glare = 0.05f

        const val Large = 24f
        const val OfText = 4.5f
        const val OfLargeText = 3f
    }
}
