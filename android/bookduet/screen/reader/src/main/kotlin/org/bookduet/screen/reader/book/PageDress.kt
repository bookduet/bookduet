package org.bookduet.screen.reader.book

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.bookduet.library.PageColours
import org.bookduet.library.Settings
import org.bookduet.screen.reader.look.Fonts
import org.bookduet.screen.reader.look.PageLook
import org.bookduet.screen.reader.look.asWritten
import org.bookduet.screen.reader.look.cssOf
import org.bookduet.screen.reader.look.pageLook
import org.bookduet.screen.reader.look.paperOf
import org.bookduet.screen.reader.page.PageStyle
import org.bookduet.screen.reader.page.ToPage

/** What is around the page: the app's colours, whether two pages fit side by side, and the app's language. */
data class Frame(val app: Color, val link: Color, val wide: Boolean, val note: PageStyle.NoteLabels)

/** The look of the page as it is told to it, in two parts: Lirelle's and ours. */
internal data class Dress(val text: PageStyle, val style: ToPage.Style)

internal class PageDress(private val settings: Settings, private val fonts: Fonts) {

    fun dresses(frames: Flow<Frame>, columns: Flow<Int>): Flow<Dress> =
        combine(settings.pageLook(), frames, columns, fonts.added) { look, frame, columns, _ ->
            Dress(textOf(look, frame, columns), ToPage.Style(cssOf(fonts.find(look.font)), columns, widthOf(columns)))
        }.distinctUntilChanged()

    private fun textOf(look: PageLook, frame: Frame, columns: Int): PageStyle {
        val paper = paperOf(look.papers.on(frame.app), frame.app)
        val groundOfApp = paperOf(PageColours.LikeApp, frame.app)
        return PageStyle(
            background = paper.ground.asWritten(),
            foreground = paper.ink.asWritten(),
            // The app's own colour for what can be tapped is made for the app's ground, which may be the opposite.
            link = (if (paper.dark == groundOfApp.dark) frame.link else paper.ink).asWritten(),
            dark = paper.dark,
            fontSizePx = look.size,
            lineHeight = look.spacing,
            marginPercent = look.margins.percent / columns,
            align = if (look.justify) PageStyle.Align.Justify else PageStyle.Align.Start,
            hyphenate = look.hyphens,
            flow = if (look.scroll) PageStyle.Flow.Scroll else PageStyle.Flow.Pages,
            maxColumns = columns,
            brightnessEdge = if (look.brightnessByEdge) PageStyle.Edge.Left else PageStyle.Edge.Off,
            highlightBlend = if (paper.dark) PageStyle.Blend.Normal else PageStyle.Blend.Multiply,
            highlightOpacity = HighlightOpacity,
            searchColor = frame.link.asWritten(),
            noteLabels = frame.note
        )
    }

    /** Two columns of up to this width; a single one stays as wide as eyes can follow. */
    private fun widthOf(columns: Int) = if (columns == 2) OfTwo else OfOne

    private companion object {
        const val HighlightOpacity = 0.4
        const val OfTwo = 580
        const val OfOne = 720
    }
}
