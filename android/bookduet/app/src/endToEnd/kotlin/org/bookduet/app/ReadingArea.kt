package org.bookduet.app

import org.bookduet.app.world.CheckedLately
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.FurtherOnTablet
import org.bookduet.app.world.Guard
import org.bookduet.app.world.GuardDictionary
import org.bookduet.app.world.GuardMarks
import org.bookduet.app.world.TwoPagesInGuard
import org.bookduet.app.world.marks
import org.bookduet.app.world.pageLook
import org.bookduet.app.world.twoPages
import org.bookduet.app.world.work
import org.bookduet.nav.ContentsPart
import org.bookduet.nav.To
import org.bookduet.screen.reader.look.Margins
import org.bookduet.store.MarkKind

private const val Book = "Белая гвардия"
private const val Quote = "звезда пастушеская — вечерняя Венера"

object ReadingArea : Area('E') {

    override val notBuilt = "E3 E7 E9 E12 E13"

    /** The page itself, which only a phone has, or what is over it. */
    private fun Walker.read() {
        go(To.Read(book()))
        expect("E1")
        if (!soon {
                exists(
                    "left in chapter"
                )
            }
        ) throw AssertionError("Expected the page of the book, but it doesn't open")
    }

    private fun Walker.book() = now { work(Book) }

    /** The menu and the lists are reached from the page, but not by taps on a drawing that needs a phone. */
    private fun over(code: String, vararg parts: World.Part, place: (Long) -> To) =
        at(code, DrawnLibrary, Guard, *parts) {
            read()
            go(place(book()))
        }

    init {
        at("E1", DrawnLibrary, Guard, GuardDictionary) { read() }
        walkFrom("E1", "E2") { tapPage(x = 0.5f, y = 0.6f) }
        from("E2", "E4", "Aa")
        over("E5") { To.Contents(it) }
        walkFrom("E1", "E6") { holdWord("пастушеская") }
        at("E8", DrawnLibrary, Guard, FurtherOnTablet) { go(To.Read(book())) }
        over("E10", CheckedLately) { To.ReaderMenu(it) }
        at("E11", DrawnLibrary, Guard) {
            read()
            go(To.SearchInBook(book()))
            type("звезда")
        }
        from("E6", "E14", "Note")
        over("E15", GuardMarks) { To.Contents(it, ContentsPart.Notes) }
        over("E16", TwoPagesInGuard) { To.TwoPages(it) }
        page()
        look()
        words()
        lists()
    }

    private fun page() {
        differs(
            "E1",
            "9 min left in chapter",
            "23 min left in chapter",
            "14 pages of the chapter are left: 23 minutes at the 31 minutes for 19 pages of the drawing E5"
        )
        differs("E2", "Chapter 1", "Глава 1", "the book names its chapters itself, as in the drawing E5")
        tapping("E10", "Bookmark this page", "put a bookmark there") {
            now { marks(Book).any { it.kind == MarkKind.Bookmark } }
        }
    }

    private fun look() {
        val steps = "it is a value between two buttons, each with a name of its own"
        differs("E4", "− 18 +", "18", steps)
        differs("E4", "− 1.5 +", "1.5", steps)
        differs("E4", "− M +", "M", steps)
        tapping("E4", "Sans", "choose the font") { isOn("E4", "Sans") == true && now { pageLook().font } == "sans" }
        tapping("E4", "PT Serif", "choose the font") { isOn("E4", "PT Serif") == true }
        differs("E4", "Text size", "Larger text", steps)
        differs("E4", "Line spacing", "Lines further apart", steps)
        differs("E4", "Margins", "Larger margins", steps)
        tapping("E4", "Text size", "make the text larger") { sees("E4", "Text size") && sees("E4", "19") }
        tapping("E4", "Line spacing", "part the lines") { sees("E4", "Line spacing") && sees("E4", "1.6") }
        tapping("E4", "Margins", "make the margins larger") {
            sees("E4", "Margins") && now { pageLook().margins } == Margins.Large
        }
        tapping("E16", "Now", "keep the choice until the book is closed") {
            isOn("E16", "Now") == true && now { twoPages(Book) } == true
        }
        tapping("E16", "All books", "make it the choice for every book") {
            isOn("E16", "All books") == true && now { twoPages(Book) } == null
        }
    }

    private fun words() {
        tapping("E6", "Highlight", "highlight the words") {
            now { marks(Book).any { it.kind == MarkKind.Highlight && it.text == "пастушеская" } } && "E1" in shown()
        }
        tapping("E6", "Copy", "copy the words") { copied() == "пастушеская" }
        tapping("E6", "Translate", "hand the words to a translator") { "translate пастушеская" in world.phone.asked }
        differs("E14", Quote, "пастушеская", "the note is about the word that was held in the drawing E6")
        tapping("E14", "Save", "keep the note") { now { marks(Book).any { it.text == "пастушеская" } } }
    }

    private fun lists() {
        val split = "the word that is searched for is in its place, and in colour"
        mapOf(
            "…две звезды: пастушеская…" to "две звезды: звезда пастушеская",
            "… Венера…" to "звезда Венера",
            "…красная над…" to "красная звезда над",
            "… играла…" to "звезда играла"
        ).forEach { (drawn, shown) ->
            differs("E11", drawn, shown, split)
            differs("E11", "$drawn звезда", shown, split)
        }
        tapping("E11", "звезда", "put the cursor among the words") { isBeingWritten() && sees("E11", "9 places") }
        val counted = "it follows from the pages: 19 pages take 31 minutes"
        differs("E5", "48 min", "38 min", counted)
        differs("E5", "40 min", "29 min", counted)
        tapping("E15", "Bookmarks", "show the bookmarks alone") { isOn("E15", "Bookmarks") == true }
    }
}
