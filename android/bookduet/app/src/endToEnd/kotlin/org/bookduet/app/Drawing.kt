package org.bookduet.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One drawing of docs/bookduet/screens, with every element on it. `build.py` there writes them. */
@Serializable
data class Drawing(
    val code: String,
    val title: String,
    val about: String,
    val way: String?,
    val taps: List<Tap>,
    val texts: List<String>,
    val switches: List<Either>,
    val choices: List<Either>,
    val fields: List<String>,
    val covers: List<String>,
    /** Which of the bar is open, on a screen with the bar. */
    val tab: String?,
    val back: Boolean,
    /** Shows a page of a book, which only a phone can draw. */
    val page: Boolean,
    val sheet: Boolean
) {
    /** What is only on this one. */
    fun without(under: Drawing) = copy(
        taps = taps - under.taps.toSet(),
        texts = texts - under.texts.toSet(),
        switches = switches - under.switches.toSet(),
        choices = choices - under.choices.toSet(),
        fields = fields - under.fields.toSet(),
        covers = covers - under.covers.toSet(),
        tab = tab.takeIf { it != under.tab }
    )

    /** [leads]: to a screen, here, undo, browser or android; [to] says which screens. */
    @Serializable
    data class Tap(val label: String, val leads: String, val to: List<String>)

    @Serializable
    data class Either(val label: String, val on: Boolean)

    companion object {
        val all: Map<String, Drawing> by lazy {
            val text = checkNotNull(Drawing::class.java.getResource("/screens.json")).readText()
            Json.decodeFromString<List<Drawing>>(text).associateBy { it.code }
        }
    }
}
