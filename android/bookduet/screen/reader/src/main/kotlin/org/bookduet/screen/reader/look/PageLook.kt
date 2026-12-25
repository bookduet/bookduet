package org.bookduet.screen.reader.look

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.bookduet.library.Choice
import org.bookduet.library.Choices
import org.bookduet.library.PageColours
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.screen.reader.R

/** How the page looks in every book, as the reader has chosen it. */
data class PageLook(
    val papers: Papers,
    /** The [PageFont.id]. */
    val font: String,
    val size: Int,
    val spacing: Double,
    val margins: Margins,
    val scroll: Boolean,
    val justify: Boolean,
    val hyphens: Boolean,
    val brightnessByEdge: Boolean
)

/** The colours of the page while the app is dark, and while it is light. */
data class Papers(val inDark: PageColours, val inLight: PageColours) {
    /** For an app whose own pages are of the colour [app]. */
    fun on(app: Color): PageColours = if (app.isDark()) inDark else inLight

    companion object {
        /** The one the reader changes when they choose the colours of the page they see. */
        fun choiceOn(app: Color): Choice<PageColours> = if (app.isDark()) Choices.PageInDark else Choices.PageInLight
    }
}

@get:StringRes
internal val PageColours.title: Int
    get() = when (this) {
        PageColours.LikeApp -> R.string.paper_like_app
        PageColours.White -> R.string.paper_white
        PageColours.Sepia -> R.string.paper_sepia
        PageColours.Dark -> R.string.paper_dark
        PageColours.Black -> R.string.paper_black
    }

/** [percent] of the width of the page, on each side. */
enum class Margins(@param:StringRes val title: Int, val percent: Double) {
    Small(R.string.margins_small, percent = 4.0),
    Medium(R.string.margins_medium, percent = 7.0),
    Large(R.string.margins_large, percent = 12.0)
}

enum class Zones(@param:StringRes val title: Int, @param:StringRes val about: Int? = null) {
    LeftMenuRight(R.string.zones_left_menu_right),
    NextOnBothSides(R.string.zones_both, R.string.zones_both_about),
    RightToLeft(R.string.zones_right_to_left)
}

enum class VolumeKeys(@param:StringRes val title: Int) {
    Off(R.string.volume_off),
    DownIsNext(R.string.volume_down),
    UpIsNext(R.string.volume_up)
}

/** What the line below the page says. */
enum class BottomLine(@param:StringRes val title: Int) {
    TimeAndPercent(R.string.bottom_time),
    PageAndPercent(R.string.bottom_page),
    Nothing(R.string.bottom_nothing)
}

/** The choices about the page, each on its own so that changing one touches no other. */
object PageChoices {
    val Font = Choices.PageFont
    val Size = Choices.PageSize
    val Spacing = choice("page.spacing", atFirst = 1.5)
    val Margin = choice("page.margins", Margins.Medium)
    val Scroll = choice("page.scroll", false)
    val Justify = choice("page.justify", true)
    val Hyphens = choice("page.hyphens", true)
    val BrightnessByEdge = choice("page.brightnessByEdge", true)

    /** From 0 to 1, or [PhoneBrightness]. */
    val Brightness = choice("page.brightness", PhoneBrightness)
    val Zone = choice("page.zones", Zones.LeftMenuRight)
    val Volume = choice("page.volumeKeys", VolumeKeys.Off)
    val Bottom = choice("page.bottomLine", BottomLine.TimeAndPercent)
    val TwoPages = choice("page.twoPages", true)

    /** How fast the reader reads, learnt from the pages turned. */
    val Speed = choice("page.charactersPerMinute", atFirst = 1100.0)

    val Sizes = 10..40
    val Spacings = 1.0..2.5
    const val SpacingStep = 0.1
}

/** As bright as the phone is. */
const val PhoneBrightness = -1.0

fun Settings.papers(): Flow<Papers> = combine(of(Choices.PageInDark), of(Choices.PageInLight), ::Papers)

fun Settings.pageLook(): Flow<PageLook> {
    fun <T> one(choice: Choice<T>): Flow<Any?> = of(choice)
    return with(PageChoices) {
        val all = listOf(Font, Size, Spacing, Margin, Scroll, Justify, Hyphens, BrightnessByEdge)
        combine(listOf(papers()) + all.map { one(it) }) { chosen ->
            var next = 0
            @Suppress("UNCHECKED_CAST")
            fun <T> take(): T = chosen[next++] as T
            PageLook(take(), take(), take(), take(), take(), take(), take(), take(), take())
        }
    }
}
