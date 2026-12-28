package org.bookduet.screen.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.bookduet.library.Choice
import org.bookduet.ui.R as UiR

/**
 * What Home can be made of. The names are in the reader's settings: they never change. [offline]: it also has something
 * to say without a connection. [quick]: only the phone is asked and answers at once, so Home waits for it.
 */
enum class HomePart(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    @StringRes val about: Int? = null,
    val offline: Boolean = false,
    val quick: Boolean = false
) {
    Continue(R.string.go_on, UiR.drawable.ic_book, offline = true, quick = true),
    Week(R.string.home_week, UiR.drawable.ic_clock, offline = true, quick = true),
    Pick(R.string.home_pick, UiR.drawable.ic_star),
    Series(R.string.next_in_series, UiR.drawable.ic_library),
    BecauseOf(R.string.home_because, UiR.drawable.ic_bookmark, R.string.home_about_because),
    Loved(R.string.home_loved, UiR.drawable.ic_award),
    Bestsellers(R.string.home_bestsellers, UiR.drawable.ic_chart),
    Added(R.string.home_added, UiR.drawable.ic_download),
    Wanted(R.string.home_wanted, UiR.drawable.ic_bookmark, R.string.home_about_wanted),
    Authors(R.string.home_authors, UiR.drawable.ic_person, R.string.home_about_authors),
    Short(R.string.home_short, UiR.drawable.ic_moon, R.string.home_about_short),
    Audio(R.string.home_audio, UiR.drawable.ic_headphones, R.string.home_about_audio),
    Passage(R.string.home_passage, UiR.drawable.ic_pen, R.string.home_about_passage, offline = true),
    Saved(R.string.saved_here, UiR.drawable.ic_phone, R.string.home_about_saved, offline = true, quick = true),
    Free(R.string.home_free, UiR.drawable.ic_globe, R.string.home_about_free);

    companion object {
        /** As Home comes. The others wait to be added. */
        val AtFirst = listOf(Continue, Week, Pick, Series, BecauseOf, Loved, Bestsellers, Added)

        /** Those the reader chose, in their order. One that a newer app wrote down is left out. */
        val Chosen = Choice("home.parts", AtFirst, { parts -> parts.joinToString(" ") { it.name } }) { text ->
            text.split(' ').mapNotNull { name -> entries.find { it.name == name } }.distinct()
        }
    }
}
