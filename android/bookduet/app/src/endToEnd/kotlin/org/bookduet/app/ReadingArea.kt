@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.CheckedLately
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnPlace
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.FurtherOnTablet
import org.bookduet.app.world.Guard
import org.bookduet.app.world.GuardAloud
import org.bookduet.app.world.GuardDictionary
import org.bookduet.app.world.GuardIsHeard
import org.bookduet.app.world.GuardMarks
import org.bookduet.app.world.GuardReadByAnna
import org.bookduet.app.world.NearTheEnd
import org.bookduet.app.world.OnOtherDevices
import org.bookduet.app.world.TwoPagesInGuard
import org.bookduet.app.world.marks
import org.bookduet.app.world.pageLook
import org.bookduet.app.world.twoPages
import org.bookduet.app.world.work
import org.bookduet.nav.ContentsPart
import org.bookduet.nav.To
import org.bookduet.screen.reader.look.Margins
import org.bookduet.store.MarkKind

private const val Skip = 15_000
private const val Book = "Белая гвардия"
private const val Quote = "звезда пастушеская — вечерняя Венера"

@Suppress("TooManyFunctions") // One for each group of drawings.
object ReadingArea : Area('E') {


    /** The page itself, which only a phone has, or what is over it. */
    private fun Walker.read() {
        open(To.Read(book()))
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
            open(place(book()))
        }

    init {
        at("E1", DrawnLibrary, Guard, GuardDictionary) { read() }
        walkFrom("E1", "E2") { tapPage(x = 0.5f, y = 0.6f) }
        at("E3", DrawnLibrary, Guard, GuardIsHeard) {
            open(To.Read(book(), listen = true))
            expect("E3")
            sees("E3", "12 min left in chapter")
        }
        from("E2", "E4", "Aa")
        over("E5") { To.Contents(it) }
        walkFrom("E1", "E6") { holdWord("пастушеская") }
        at("E8", DrawnLibrary, Guard, FurtherOnTablet) { open(To.Read(book())) }
        devices()
        over("E10", CheckedLately) { To.ReaderMenu(it) }
        at("E11", DrawnLibrary, Guard) {
            read()
            open(To.SearchInBook(book()))
            type("звезда")
        }
        from("E6", "E14", "Note")
        at("E17", DrawnLibrary, Guard, GuardDictionary, DrawnVoices, GuardReadByAnna) {
            open(To.Read(book(), listen = true))
            if (!soon { heard()?.sentence != null }) throw AssertionError("The voice says nothing: ${heard()}")
            holdWord("пастушеская", heard()?.sentence)
        }
        walkFrom("E17", "E18") {
            tap("E17", "Said wrong")
            tap("E18", "па\u0301стушеская")
        }
        over("E15", GuardMarks) { To.Contents(it, ContentsPart.Notes) }
        over("E16", TwoPagesInGuard) { To.TwoPages(it) }
        listening()
        page()
        look()
        words()
        lists()
    }

    private fun devices() {
        over("E9", GuardAloud, OnOtherDevices) { To.Devices(it) }
        val named = "a device has the name its owner gave it, in the middle of a line too"
        differs("E9", "Audiobook, tablet", "Audiobook, Tablet", named)
        tapping("E9", "Check again", "ask the servers", { world.server.requestCount }) { before ->
            world.server.requestCount > before as Int
        }
        tapping("E9", "Tablet", "go to the tablet's page") { isOnPage(Book, 41) }
        tapping("E9", "Go", "go to the first of them") { isOnPage(Book, 41) }
        tapping("E9", "Web reader", "go to that page") { isOnPage(Book, 12) }
        tapping("E9", "This phone", "stay") { isOnPage(Book, 5) }
        tapping("E9", "Audiobook, tablet", "play from there") { sees("E7", "[pause]") && isHeard(Book, 7_080_000) }
        tapping(
            "E8",
            "Go to page 41",
            "go there, with a way back"
        ) { isOnPage(Book, 41) && sees("E1", "Back to page 5") }
        tapping("E8", "Stay on page 5", "stay") { isOnPage(Book, 5) }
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
        mapOf("E6" to "E1", "E17" to "E3").forEach { (words, page) ->
            tapping(words, "Highlight", "highlight the words") {
                now { marks(Book).any { it.kind == MarkKind.Highlight && it.text == "пастушеская" } } && page in shown()
            }
            tapping(words, "Copy", "copy the words") { copied() == "пастушеская" }
            tapping(words, "Translate", "hand the words over") { "translate пастушеская" in world.phone.asked }
        }
        tapping("E18", "All my books", "change the word everywhere") { isOn("E18", "All my books") == true }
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

    private fun listening() {
        // The time on this drawing is in minutes: too coarse to tell.
        tapping("E3", "−15", "go back 15 seconds", { heardAt() }) { before -> heardAt() < before as Long }
        tapping("E3", "+15", "go forward 15 seconds", { heardAt() + Skip }) { after -> heardAt() >= after as Long }
        tapping("E3", "[pause]", "stop") { sees("E3", "[play]") }

        at("E7", DrawnLibrary, DrawnPlace) { openPlayer() }
        if (Checks.OnPhone) {
            val real = "a real voice goes on while the test looks"
            differs("E7", "14:05", "14:0", real)
            differs("E7", "−19:32", "−19:", real)
        }
        tapping("E7", "−15", "go back 15 seconds") { sees("E7", "13:5") }
        tapping("E7", "+15", "go forward 15 seconds") { sees("E7", "14:2") }
        tapping("E7", "[pause]", "stop") { sees("E7", "[play]") }
        tapping("E7", "Bookmark", "keep the place") {
            val marks = runBlocking { world.database.marks().of(world.work("Жизнь Пи")).first() }
            marks.singleOrNull()?.run { inAudio && copy != null && chapter == "Глава 31" } == true
        }

        from("E7", "E12", "1.0×")
        listOf("0.8×", "1.2×", "1.5×", "2.0×").forEach { speed ->
            tapping("E12", speed, "change the speed") { isOn("E12", speed) == true }
        }

        at("E13", DrawnLibrary, NearTheEnd) {
            openPlayer()
            tap("E7", "[sleep timer]")
        }
        tapping("E13", "End of chapter", "start the timer") { sees("E7", "Stops at the end of the chapter") }
        tapping("E13", "15 minutes", "start the timer") { sees("E7", "Stops in 15 min") }
        tapping("E13", "30 minutes", "start the timer") { sees("E7", "Stops in 30 min") }
        tapping("E13", "Other time", "offer other times") { sees("E13", "45 min") }
    }

    private fun heard() = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening.now.value

    private fun heardAt(): Long = heard()?.atMillis ?: 0

    /** The skipping and the marking are there once the file is open. */
    private fun Walker.openPlayer() {
        open(To.Player(runBlocking { world.work("Жизнь Пи") }))
        expect("E7")
        sees("E7", "Глава 31")
    }
}
