package org.bookduet.screen.reader.page

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What the page is told. The names are those of Lirelle's page (reader.js) and of our addition to it (duet.js). */
@Serializable
sealed interface ToPage {

    /** Answered by our addition, not by Lirelle's page. */
    @Serializable sealed interface Ours : ToPage

    @Serializable @SerialName("open")
    data class Open(
        val base: String,
        val format: String,
        val settings: PageStyle,
        val cfi: String? = null,
        val fraction: Double? = null
    ) : ToPage

    @Serializable @SerialName("goTo")
    data class GoTo(val cfi: String? = null, val href: String? = null, val fraction: Double? = null) : ToPage

    @Serializable @SerialName("next") data object Next : ToPage

    @Serializable @SerialName("prev") data object Back : ToPage

    @Serializable @SerialName("settings") data class Restyle(val settings: PageStyle) : ToPage

    @Serializable @SerialName("highlights") data class Highlights(val items: List<DrawnHighlight>) : ToPage

    @Serializable @SerialName("putHighlight") data class PutHighlight(val item: DrawnHighlight) : ToPage

    @Serializable @SerialName("removeHighlight") data class RemoveHighlight(val id: String) : ToPage

    @Serializable @SerialName("bookmarks") data class Bookmarks(val items: List<DrawnBookmark>) : ToPage

    @Serializable @SerialName("clearSelection") data object ClearSelection : ToPage

    /** [query] has from 2 to 200 characters. */
    @Serializable @SerialName("search") data class Search(val searchId: Int, val query: String) : ToPage

    @Serializable @SerialName("clearSearch") data object ClearSearch : ToPage

    /** Goes there and outlines what was found. */
    @Serializable @SerialName("showSearchResult") data class ShowFound(val cfi: String) : ToPage

    @Serializable @SerialName("closeNote") data object CloseNote : ToPage

    /** The reader's font, and how many columns a page may have, each at most [columnWidth] wide. */
    @Serializable @SerialName("style")
    data class Style(val css: String, val columns: Int, val columnWidth: Int) : Ours

    /** Asks how long the book is and where its chapters start: [FromPage.Measured]. */
    @Serializable @SerialName("measure") data object Measure : Ours

    /** Asks how far into the book each of [cfis] is: [FromPage.Where]. */
    @Serializable @SerialName("where") data class Where(val asked: Int, val cfis: List<String>) : Ours

    /**
     * Shows the sentence at [cfi], which a voice says now, or none. When it isn't on the page, the page goes there if
     * it is to [follow]. Else it says whether it is: [FromPage.VoiceShown].
     */
    @Serializable @SerialName("voice")
    data class Voice(val cfi: String?, val color: String = "", val follow: Boolean = false) : Ours

    /** Asks for the word at a point of the page, in parts of its width and height: [FromPage.At]. */
    @Serializable @SerialName("at") data class At(val asked: Int, val x: Double, val y: Double) : Ours
}

/** How the text looks. Colours are written `#rrggbb`. */
@Serializable
data class PageStyle(
    val background: String,
    val foreground: String,
    val link: String,
    val dark: Boolean,
    val fontSizePx: Int,
    val lineHeight: Double,
    val marginPercent: Double,
    val align: Align,
    val hyphenate: Boolean,
    val flow: Flow,
    val maxColumns: Int,
    val brightnessEdge: Edge,
    val highlightBlend: Blend,
    val highlightOpacity: Double,
    val searchColor: String,
    val noteLabels: NoteLabels
) {
    @Serializable enum class Align { @SerialName("justify") Justify, @SerialName("start") Start }

    @Serializable enum class Flow { @SerialName("paginated") Pages, @SerialName("scrolled") Scroll }

    @Serializable enum class Edge { @SerialName("left") Left, @SerialName("off") Off }

    @Serializable enum class Blend { @SerialName("multiply") Multiply, @SerialName("normal") Normal }

    /** What the panel of a footnote says around the note. */
    @Serializable data class NoteLabels(val goTo: String, val title: String)
}

@Serializable data class DrawnHighlight(val id: String, val cfi: String, val color: String, val note: Boolean)

@Serializable data class DrawnBookmark(val id: String, val cfi: String)

/** What the page says. */
@Serializable
sealed interface FromPage {

    @Serializable @SerialName("ready") data object Ready : FromPage

    @Serializable @SerialName("opened")
    data class Opened(
        val toc: List<Entry> = emptyList(),
        val dir: String = "ltr",
        val fixedLayout: Boolean = false,
        val title: String? = null
    ) : FromPage {
        @Serializable data class Entry(val id: Int, val label: String, val href: String, val depth: Int)
    }

    /** What is on the page now. [page] counts in the section, from 1. [fraction] is where the page ends. */
    @Serializable @SerialName("relocated")
    data class Moved(
        val cfi: String,
        val fraction: Double,
        val sectionIndex: Int,
        val page: Int? = null,
        val pages: Int? = null,
        val tocId: Int? = null,
        val atEnd: Boolean = false,
        val userMove: Boolean = false,
        val byHost: Boolean = false,
        val bookmarkIds: List<String> = emptyList()
    ) : FromPage {
        /** The reader has turned to it: the page calls it theirs, too, when the app goes somewhere. */
        val turned: Boolean get() = userMove && !byHost
    }

    /** The reader turned the last page. */
    @Serializable @SerialName("pastEnd") data object PastEnd : FromPage

    @Serializable @SerialName("turning") data object Turning : FromPage

    /** Both from 0 to 1, from the top left. */
    @Serializable @SerialName("tap") data class Tap(val x: Double, val y: Double) : FromPage

    /** A finger going up or down the left edge. [delta] is a part of the height, up being more. */
    @Serializable @SerialName("brightness")
    data class Brightness(val phase: String, val delta: Double) : FromPage

    @Serializable @SerialName("link") data class Link(val href: String, val external: Boolean) : FromPage

    @Serializable @SerialName("error") data class Failed(val code: String, val message: String = "") : FromPage

    @Serializable @SerialName("selection")
    data class Selected(
        val cfi: String,
        val text: String,
        val bounds: Bounds,
        val exactId: String? = null
    ) : FromPage

    @Serializable @SerialName("selectionCleared") data object Unselected : FromPage

    @Serializable @SerialName("highlightTap") data class HighlightTap(val id: String) : FromPage

    @Serializable @SerialName("searchResults")
    data class Found(val searchId: Int, val groups: List<Group>) : FromPage {
        @Serializable data class Group(val results: List<Hit>)

        @Serializable data class Hit(val cfi: String, val pre: String, val match: String, val post: String)
    }

    @Serializable @SerialName("searchDone")
    data class SearchDone(val searchId: Int, val total: Int, val truncated: Boolean) : FromPage

    @Serializable @SerialName("noteOpened") data object NoteOpened : FromPage

    @Serializable @SerialName("noteClosed") data object NoteClosed : FromPage

    /** [starts] says where each section begins, from 0 to 1, and [places] where each entry of the contents does. */
    @Serializable @SerialName("measured")
    data class Measured(val starts: List<Double>, val places: List<At>, val characters: Int) : FromPage {
        @Serializable data class At(val id: Int, val at: Double)
    }

    @Serializable @SerialName("where") data class Where(val asked: Int, val places: Map<String, Double>) : FromPage

    @Serializable @SerialName("voiceShown") data class VoiceShown(val shown: Boolean) : FromPage

    /** [cfi] is null where there is no word. [spoken] says whether the voice says it now. */
    @Serializable @SerialName("at")
    data class At(val asked: Int, val cfi: String? = null, val spoken: Boolean = false) : FromPage
}

/** Where something is on the page, in parts of its width and height. */
@Serializable data class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double)

private val Wire = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** A book can't make the page say more than this at once. */
private const val LongestMessage = 4 * 1024 * 1024

/** Null for what isn't one of ours: the page has messages this app doesn't need. */
internal fun fromPage(text: String): FromPage? = if (text.length > LongestMessage) {
    null
} else {
    try {
        Wire.decodeFromString<FromPage>(text)
    } catch (_: SerializationException) {
        null
    }
}

/** The script that hands [message] to the page. As text in a script it needs more care than as JSON. */
internal fun scriptOf(message: ToPage): String {
    val json = Wire.encodeToString(Wire.encodeToString<ToPage>(message))
        .replace("<", "\\u003c").replace(">", "\\u003e").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    val listener = if (message is ToPage.Ours) "duet" else "lirelle"
    return "window.$listener.receive($json)"
}
