package org.bookduet.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.FourAuthors
import org.bookduet.app.world.FreeLibraries
import org.bookduet.app.world.NoServerOfOurs
import org.bookduet.app.world.NothingRead
import org.bookduet.app.world.OtherReaders
import org.bookduet.app.world.RatingSites
import org.bookduet.app.world.ReadLately
import org.bookduet.app.world.ReadsBulgakov
import org.bookduet.app.world.ThreeSeries
import org.bookduet.app.world.WantsCourts
import org.bookduet.nav.DiscoverPart
import org.bookduet.nav.To
import org.bookduet.store.Hidden

object DiscoverArea : Area('C') {

    init {
        parts()
        bestLists()
        searching()
        aboutSuggestions()
    }

    private fun parts() {
        at("C1", DrawnLibrary, ReadLately, FourAuthors, ReadsBulgakov, OtherReaders, FreeLibraries) {
            tab("Discover")
        }
        differs(
            "C1",
            "You liked two other Bulgakov books.",
            "You liked 2 other books by Михаил Булгаков.",
            "a name can't be put in front of what it has in every language, and a library names its authors in full"
        )
        tapping("C1", "Another", "suggest another book") { sees("C1", "62K") }

        from("C1", "C2", "All")
        from("C1", "C7", "Free")
        from("C1", "C8", "Shops", parts = listOf(WantsCourts))
        tapping("C7", "Search free books", "let one type") { isBeingWritten() }
        tapping("C7", "Books", "leave out what is heard") { !exists("Free audiobooks") }
        tapping("C7", "Audiobooks", "leave out what is read") { !exists("Free books others love") }
        tapping("C7", "Русский", "leave out other languages") { sees("C7", "Белые ночи") && !exists("Dracula") }
    }

    private fun bestLists() {
        from("C2", "C3", "Fantasy")
        listOf("Highest rated", "Hidden gems").forEach { order ->
            tapping("C3", order, "show the books in another order") { isOn("C3", order) == true }
        }
        // How many a list has can only be said when the reader has read none of them.
        arriving("C4", To.Filter("Fantasy"), DrawnLibrary, NothingRead, OtherReaders, FreeLibraries)
        listOf("FantLab", "LiveLib", "Hardcover", "Has audiobook", "Free", "Yours", "100", "1K", "10K").forEach { one ->
            tapping("C4", one, "keep to it") { isOn("C4", one) == true }
        }
        at("C14", DrawnLibrary, FourAuthors, ReadsBulgakov, NoServerOfOurs, RatingSites, FreeLibraries) {
            open(To.Discover(DiscoverPart.All))
        }
        from("C2", "C10", "Bestsellers")
        tapping("C10", "Most sold", "put them as the shop has them") {
            sees("C10", "Most sold first, as Amazon UK counts it.")
        }
        tapping("C10", "Best loved", "be what is chosen") { isOn("C10", "Best loved") == true }
        tapping("C10", "Audible UK", "show what sells there") { !exists("Bestseller one") }
        tapping("C10", "Litres", "show what sells there") { sees("C10", "Омон Ра") }
        walkFrom("C2", "C11", ThreeSeries) { tap("C2", "By author") }
        listOf("Fantasy", "Классика").forEach { genre ->
            tapping("C11", genre, "show its authors") { isOn("C11", genre) == true }
        }
    }

    private fun searching() {
        walkFrom("C1", "C5") {
            tap("C1", "Title, author, or a mood")
            write("C5", "пелевин")
        }
        differs(
            "C5",
            "пелевин",
            null,
            "what is typed is in the field and can be typed over; only other words lead to nothing found"
        )
        walkFrom("C1", "C13") {
            tap("C1", "Title, author, or a mood")
            write("C5", "пилевен")
        }
        tapping("C13", "пилевен", "let it be changed") { isBeingWritten() }
        tapping("C13", "Remember it for later", "look for it again some day") { exists("Remembered: пилевен") }
    }

    private fun aboutSuggestions() {
        walkFrom("C1", "C6") { hold("C1", "Ананасная вода") }
        differs(
            "C6",
            "Ананасная вода для прекрасной дамы",
            "Ананасная вода",
            "the cover beside it has the short title, and one book has one title"
        )
        tapping("C6", "Not for me", "keep it out of suggestions") { reading("Ананасная вода")?.notMyTaste == true }

        from("C2", "C9", "[more menu]")
        tapping("C9", "Hide this row", "take it out of Discover") {
            runBlocking { world.database.tastes().hidden().first() }.any { it.kind == Hidden.Row }
        }

        over("C12", under = "C2")
        walkFrom("C2", "C12") {
            hold("C2", "The Courts of Chaos")
            tap("C6", "Not for me")
        }
        tapping("C12", "Hidden from suggestions", "put the message away") { !exists("Hidden from suggestions") }
        tapping("C12", "Undo", "take it back") { sees("C2", "The Courts of Chaos") }
    }
}
