package org.bookduet.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Every place in the app one can go to, with what it needs to know. Screens name each other only by these. The code
 * beside each is its drawing in docs/bookduet/screens.
 */
@Serializable
sealed interface To : NavKey {

    /** Shown at the bottom, over the screen it is opened from. */
    sealed interface Sheet : To

    /** Reached from the bar. Every other place covers the bar, unless it is [InTab]. */
    sealed interface Tab : To

    /** Opened from a tab, and keeps the bar. */
    sealed interface InTab : To

    // A. First start
    /** A1 */ @Serializable data object Start : To
    /** A2 */ @Serializable data object PhoneFolders : To
    /** A4 */ @Serializable data object UnreadableFiles : To
    /** B6 */ @Serializable data class ProtectedFile(val source: String, val key: String) : To

    // B. Home and library
    /** B1, and A3, B5, B13 and B16 as things are */ @Serializable data object Home : Tab
    /** B15 */ @Serializable data object ArrangeHome : To
    /** B2, B8, B9 and B10; B4 while books are ticked, and B14 the first time */
    @Serializable data class Library(val part: LibraryPart = LibraryPart.Books, val list: Long? = null) : Tab
    /** B7 */ @Serializable data object SortAndFilter : Sheet
    /** B3 */ @Serializable data class Series(val name: String, val author: String) : InTab
    /** B11 */ @Serializable data class Author(val name: String) : InTab
    /** B12 */ @Serializable data class AddToList(val books: List<BookRef> = emptyList()) : Sheet

    // C. Discover
    /** C1, C2, C7 and C8 */ @Serializable data class Discover(val part: DiscoverPart = DiscoverPart.Mine) : Tab
    /** C3. With [row], everything in that row of Discover instead of a genre. [yours]: only the reader's own books. */
    @Serializable data class BestOf(val genre: String? = null, val row: String? = null, val yours: Boolean = false) :
        InTab
    /** C4. [genre] is that of the list it is opened from. */
    @Serializable data class Filter(val genre: String? = null) : Sheet
    /** C5 and C13 */ @Serializable data class Search(val text: String = "") : InTab
    /** C6. [yours] is as in [BestOf]. Without a [row] there is no reason to give. */
    @Serializable data class WhyThis(val row: String?, val book: BookRef, val yours: Boolean = false) : Sheet
    /** C9 */ @Serializable data class RowOptions(val row: String, val yours: Boolean = false) : Sheet
    /** C10 */ @Serializable data object Bestsellers : InTab
    /** C11 */ @Serializable data object BestAuthors : InTab

    // D. A book
    /** D1, D2 or D9: yours, not yours yet, or free */ @Serializable data class Book(val book: BookRef) : To
    /** D3 */ @Serializable data class Scores(val book: BookRef) : To
    /** D4 */ @Serializable data class Narrators(val work: Long) : To
    /** D5 */ @Serializable data class Finished(val work: Long) : To
    /** D6 */ @Serializable data class BookMenu(val work: Long) : Sheet
    /** D7 */ @Serializable data class AboutBook(val book: BookRef) : To
    /** D8 */ @Serializable data class AiVoice(val work: Long) : To
    /** D18 */ @Serializable data class MakeBook(val work: Long) : Sheet
    /** D10 */ @Serializable data class BackFromShop(val book: BookRef, val shop: String) : To
    /** D11 */ @Serializable data class Editions(val work: Long) : To

    // E. Reading and listening
    /**
     * E1, with E2, E3, E6, E8 and E14 as things are. [at] is a place as the reader's page writes it, or to [listen]
     * from, how many milliseconds into the sound of [copy]. [again] tells a wish from the same one before.
     */
    @Serializable data class Read(
        val work: Long,
        val at: String? = null,
        val copy: Long? = null,
        val listen: Boolean = false,
        val again: Int = 0
    ) : To
    /** E4 */ @Serializable data class PageLook(val work: Long) : Sheet
    /** E5 and E15 */ @Serializable data class Contents(
        val work: Long,
        val part: ContentsPart = ContentsPart.Chapters
    ) : To
    /** E7 */ @Serializable data class Player(val work: Long, val copy: Long? = null, val atMillis: Long? = null) : To
    /** E9 */ @Serializable data class Devices(val work: Long) : To
    /** E10 */ @Serializable data class ReaderMenu(val work: Long) : Sheet
    /** E11 */ @Serializable data class SearchInBook(val work: Long) : To
    /** E12 */ @Serializable data object Speed : Sheet
    /** E12 for books that have no speed of their own */ @Serializable data object UsualSpeed : Sheet
    /** E13 */ @Serializable data object SleepTimer : Sheet
    /** E13 for the timer beside the play button of the lock screen */ @Serializable data object UsualSleepTimer : Sheet
    /** E16 */ @Serializable data class TwoPages(val work: Long) : Sheet

    // F. More, and reading stats
    /** F1 */ @Serializable data object More : Tab
    /** F2, F3, F4 and F13 */ @Serializable data class Stats(val period: Period = Period.Week) : To
    /** F5 */ @Serializable data object Goals : To
    /** F6 */ @Serializable data object AllNotes : To
    /** F7 */ @Serializable data object Downloads : To
    /** F8 */ @Serializable data object FinishedBooks : To
    /** F9 */ @Serializable data class TimeByBook(val work: Long? = null) : To
    /** F10 */ @Serializable data object Awards : To
    /** F11 */ @Serializable data class ShareNotes(val work: Long? = null) : Sheet
    /** F12 */ @Serializable data object Help : To
    @Serializable data object Licences : To
    @Serializable data class Licence(val component: String) : To

    // G. Taste and history
    /** G1 */ @Serializable data object Taste : To
    /** G2 */ @Serializable data object BringHistory : To
    /** G3 and G4. [group] shows only the books of one group, by its name in the phone's database. */
    @Serializable data class WhatCounts(
        val import: Long,
        val part: PastPart = PastPart.Groups,
        val group: String? = null
    ) : To
    /** G5 */ @Serializable data class UnsureMatches(val import: Long) : To
    /** G6 */ @Serializable data object NotMyTaste : To
    /** G7 */ @Serializable data object KindleHistory : To
    /** G8 */ @Serializable data object PublicProfile : To
    /** G9 */ @Serializable data class Columns(val import: Long) : To
    /** G10 */ @Serializable data object LikedBooks : To
    /** G11, G13 */ @Serializable data class AddTaste(val liked: Boolean) : To
    /** G12 */ @Serializable data class ImportDone(val import: Long) : To

    // H. Settings
    /** H1 */ @Serializable data object Settings : To
    /** H2 */ @Serializable data object Look : To
    /** H3 */ @Serializable data object PageSettings : To
    /** H4 */ @Serializable data object Listening : To
    /** H5 */ @Serializable data object Notifications : To
    /** H6 */ @Serializable data object Country : To
    /** H7 */ @Serializable data object Privacy : To
    /** H8 */ @Serializable data object BackUp : To
    /** H9 */ @Serializable data object Fonts : To
    /** H10 */ @Serializable data object TapZones : To
    /** H11 */ @Serializable data object Voices : To
    /** H12 */ @Serializable data object Dictionaries : To

    // I. Sources. H13 (a short choice) and I17 (are you sure?) are parts every screen can show: see ui.
    /** I1 */ @Serializable data object Sources : To
    /** I2 */ @Serializable data object AddSource : To
    /** I3, I4, I5, I13 and I14, with I6 above the form. [source] when changing one that is there. */
    @Serializable data class SignIn(val kind: String, val source: String? = null) : To
    /** I7 */ @Serializable data object Hardcover : To
    /** I8 and I9 over it, or I18 without a server */ @Serializable data object RatingSources : To
    /** I10 */ @Serializable data class Source(val id: String) : To
    /** I11 */ @Serializable data object Shops : To
    /** I12 */ @Serializable data class Shop(val id: String) : To
    /** I15 */ @Serializable data class ConnectionDetails(val kind: String, val source: String? = null) : To
    /** I16 */ @Serializable data class LibrariesToShow(val source: String) : To
    /** I19 */ @Serializable data object WhatServerAdds : To
}

/** A book, whether it is the reader's own. */
@Serializable
sealed interface BookRef {
    /** A work in the phone's database. */
    @Serializable data class Yours(val work: Long) : BookRef
    /** One the reader doesn't have, as remembered in the phone's database. */
    @Serializable data class Elsewhere(val id: Long) : BookRef
}

enum class LibraryPart { Books, Series, Authors, Lists }

enum class DiscoverPart { Mine, Free, Shops, All }

enum class ContentsPart { Chapters, Notes, Bookmarks }

enum class Period { Week, Month, Year, All }

enum class PastPart { Groups, Authors, Books }
