package org.bookduet.app

import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.Walker.Companion.has
import org.bookduet.app.world.AcademyCame
import org.bookduet.app.world.AmpirIsOpen
import org.bookduet.app.world.FirstDay
import org.bookduet.app.world.NoServerOfOurs
import org.bookduet.app.world.NobodyRated
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnPlace
import org.bookduet.app.world.FourAuthors
import org.bookduet.app.world.FourHundredBooks
import org.bookduet.app.world.InFlight
import org.bookduet.app.world.LargeBooks
import org.bookduet.app.world.NotAskedYet
import org.bookduet.app.world.OtherReaders
import org.bookduet.app.world.RatedBooks
import org.bookduet.app.world.RatingSites
import org.bookduet.app.world.ReadLately
import org.bookduet.app.world.Refused161
import org.bookduet.app.world.ThreeSeries
import org.bookduet.app.world.TwoLists
import org.bookduet.app.world.WeekAtHome
import org.bookduet.app.world.work
import org.bookduet.nav.To

object LibraryArea : Area('B') {

    init {
        from("A4", "B6", "Dune.azw")
        home()
        at("B2", DrawnLibrary, NobodyRated) { tab("Library") }
        walkFrom("B2", "B4", LargeBooks) {
            // It is found by scrolling, which can't begin before the books are there.
            soon { exists("Белая гвардия") }
            find("B2", has("The Guns of Avalon"))!!.performTouchInput { longClick() }
            expect("B4")
            tap("B4", "Черный маг")
        }
        at("B14", DrawnLibrary, NoServerOfOurs, RatingSites, NotAskedYet) { tab("Library") }
        over("B14", "B2")
        tapping("B14", "Show ratings", "show what both sites say") {
            soon { "B14" !in shown() } && later { score("Жизнь Пи") != null && score("Белая гвардия") != null } &&
                sees("B2", "4.3")
        }
        tapping("B14", "Not now", "close, and ask nobody") {
            soon { "B14" !in shown() } && sees("B2", "Белая гвардия") && !soon { world.asksForRatings.isNotEmpty() }
        }
        from("B2", "B7", "[sort icon]", parts = listOf(FourHundredBooks, RatedBooks))
        from("B2", "B8", "Series", parts = listOf(ThreeSeries))
        from("B8", "B3", "Chronicles of Amber You have 2 of 10, 1 read")
        from("B2", "B9", "Authors", parts = listOf(FourAuthors))
        from("B9", "B11", "Виктор Пелевин")
        from("B2", "B10", "Lists", parts = listOf(TwoLists, Refused161))
        walkFrom("D6", "B12", TwoLists) { tap("D6", "Add to a list") }

        listOf("B2", "B8", "B9", "B10").forEach { code ->
            tapping(code, "Search my books", "wait for a text") { soon { writes() } }
        }
        tapping("B2", "On this phone", "leave out what isn't there") {
            isOn("B2", "On this phone") == true && !exists("Черный маг") && sees("B2", "Белая гвардия")
        }
        tapping("B2", "Audiobooks", "leave out books without a voice") {
            isOn("B2", "Audiobooks") == true && !exists("Черный маг") && sees("B2", "Жизнь Пи")
        }
        tapping("B2", "Unread", "leave out what was opened") {
            isOn("B2", "Unread") == true && !exists("Белая гвардия") && sees("B2", "Черный маг")
        }
        tapping(
            "B4",
            "All",
            "tick every book"
        ) { isOn("B4", "Белая гвардия") == true && isOn("B4", "Жизнь Пи") == true }
        tapping("B4", "Mark as finished", "finish both") {
            listOf("The Guns of Avalon", "Черный маг").all { reading(it)?.finishedAt != null }
        }
        tapping("B4", "Not my taste", "keep both out of suggestions") {
            listOf("The Guns of Avalon", "Черный маг").all { reading(it)?.notMyTaste == true }
        }
        listOf(
            "Last opened", "Title", "Author", "Added", "3.5", "4.0", "4.3", "Unread", "Finished", "Has audiobook",
            "Not my taste", "This phone", "Home server"
        ).forEach { label -> tapping("B7", label, "switch on") { isOn("B7", label) == true } }
        tapping("B11", "Follow", "follow him") { exists("Following") }
        tapping("B11", "Yours", "leave out the rest") { isOn("B11", "Yours") == true && !exists("Омон Ра") }
        tapping("B11", "Audiobooks", "leave out books without a voice") {
            isOn("B11", "Audiobooks") == true && !exists("Ананасная вода")
        }
        tapping("B12", "New list", "ask for its name") { soon { writes() } }
        tapping("B12", "Done", "close") { "B12" !in shown() }

        at("B13", DrawnLibrary, DrawnPlace, ReadLately, WeekAtHome, AmpirIsOpen, AcademyCame, OtherReaders) {
            open(To.Player(runBlocking { world.work("Жизнь Пи") }))
            expect("E7")
            tap("E7", "Back")
        }
        tapping("B13", "[pause]", "stop") { sees("B13", "[play]") }
    }

    private fun home() {
        at("B1", DrawnLibrary, ReadLately, WeekAtHome, AmpirIsOpen, AcademyCame, OtherReaders) {}
        at("B5", DrawnLibrary, ReadLately, WeekAtHome, InFlight) {}
        at("B16", DrawnLibrary, ReadLately, FirstDay, OtherReaders) {}
        listOf("B1", "B13", "B16").forEach { code ->
            tapping(code, "Another", "suggest another book") { exists("You haven't read it yet.") }
        }
        from("B1", "B15", "Arrange Home")
        val atFirst = listOf(
            "Continue", "This week and goal", "Picked for you", "Next in your series", "Because you read …",
            "Loved by many, in your library", "Bestsellers", "Just added"
        )
        val others = listOf(
            "Want to read", "Your authors", "Short, for one evening", "Yours, now as audiobooks",
            "A passage you marked", "Saved on this phone", "Free books others love"
        )
        atFirst.forEach { part ->
            tapping("B15", "Take away $part", "put it below") { sees("B15", "Add $part") }
        }
        others.forEach { part -> tapping("B15", "Add $part", "put it on Home") { sees("B15", "Take away $part") } }
        tapping("B15", "Back to how it was", "leave the parts that come with the app") {
            atFirst.all { sees("B15", "Take away $it") }
        }
    }

    private fun Walker.writes() = app.onAllNodes(isFocused()).fetchSemanticsNodes(false).isNotEmpty()
}

/** The score of the book [title] that the phone shows. */
internal fun Walker.score(title: String): Double? =
    runBlocking { world.database.books().work(world.work(title)).first()?.score }

/** What the phone remembers of the reader and the book [title]. */
internal fun Walker.reading(title: String) = runBlocking { world.database.readings().of(world.work(title)).first() }
