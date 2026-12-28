package org.bookduet.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.AmazonsFile
import org.bookduet.app.world.AnswerForDet
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnTaste
import org.bookduet.app.world.FantLabReader
import org.bookduet.app.world.GenresRead
import org.bookduet.app.world.HasNemesis
import org.bookduet.app.world.PickedBooks
import org.bookduet.app.world.SourcesWithHistory
import org.bookduet.app.world.pickBooksCsv

object TasteArea : Area('G') {

    init {
        yourTaste()
        bringing()
        whatCounts()
        doneAndNot()
    }

    private fun Walker.toTaste() {
        tab("More")
        tap("F1", "Your taste")
        expect("G1")
    }

    private fun yourTaste() {
        at("G1", DrawnLibrary, DrawnTaste) { toTaste() }
        tapping("G1", "[my words]", "let them be written") { exists("Save") }
        tapping("G1", "Horror", "take it away") {
            runBlocking { world.database.tastes().all().first() }.none { it.name == "Horror" }
        }

        choosingGenres()

        at("G10", DrawnLibrary, PickedBooks) {
            toTaste()
            tap("G1", "Bring my history")
            tap("G2", "No history?")
        }
        tapping("G10", "Find a book", "let one be typed") { isBeingWritten() }
    }

    private fun choosingGenres() {
        walkFrom("G1", "G11", GenresRead) { tap("G1", "+ Add") }
        tapping("G11", "Genre, author or theme", "let one be typed") { isBeingWritten() }
        listOf(
            "Science fiction", "Humour", "Adventure", "Biography", "Business", "Children's books", "Classics", "Comics",
            "Crime", "Essays", "Horror", "Roger Zelazny", "Виктор Пелевин"
        ).forEach { name -> tapping("G11", name, "say that they like it") { says(name, liked = true) } }

        walkFrom("G11", "G13", AnswerForDet) {
            write("G11", "дет")
            tap("G13", "Детектив")
        }
        tapping("G13", "дет", "let it be changed") { isBeingWritten() }
        listOf("Детская литература", "Dette Example", "Detectives in space").forEach { name ->
            tapping("G13", name, "say that they like it") { says(name, liked = true) }
        }
        listOf("G11", "G13").forEach { code ->
            tapping(code, "Never show", "let them say what they never want to see") {
                tap(code, if (code == "G11") "Adventure" else "Dette Example")
                says(if (code == "G11") "Adventure" else "Dette Example", liked = false)
            }
        }
    }

    private fun Walker.says(name: String, liked: Boolean) =
        runBlocking { world.database.tastes().all().first() }.any { it.name == name && it.liked == liked }

    private fun bringing() {
        at("G2", DrawnLibrary, SourcesWithHistory, AmazonsFile, FantLabReader) {
            toTaste()
            tap("G1", "Bring my history")
        }
        tapping("G2", "Another file", "ask for a table", before = { world.pickBooksCsv() }) { true }
        from("G2", "G7", "Kindle and Audible")
        walkFrom("G2", "G8") {
            tap("G2", "LiveLib or FantLab")
            write("G8", "reader")
        }
        differs("G8", "LiveLib", "FantLab", ForbidsApps)
        differs("G8", "FantLab", "LiveLib", ForbidsApps)
        tapping("G8", "FantLab", "say why the site isn't read, and take a file") { sees("G8", "Choose a file") }
        differs(
            "G8",
            "248 read, 201 rated",
            "248 rated",
            "FantLab's service for apps gives ratings, and no other books"
        )
        differs(
            "G8",
            "Read slowly and only once, about 10 minutes. " +
                "LiveLib has no official way to do this, so it may stop working.",
            "Read once, page by page, through FantLab's own service for apps.",
            "FantLab has an official way, and it takes seconds"
        )
        walkFrom("G2", "G9") {
            world.pickBooksCsv()
            tap("G2", "Another file")
        }
    }

    private const val ForbidsApps =
        "point 3.2.11 of LiveLib's terms forbids apps to read it, so FantLab is the one that is read, and stands first"

    private fun whatCounts() {
        from("G7", "G3", "I have the file")
        walkFrom("G3", "G4") {
            tap("G3", "Authors")
            tap("G4", "Agatha Christie", row)
            tap("G4", "Nemesis")
            // Of the last one a book was never opened. It counts in the drawing, and makes up for Nemesis.
            tap("G4", "Виктор Пелевин", row)
            tap("G4", "Непобедимое Солнце")
            tap("G4", "Agatha Christie", row)
        }
        tapping("G4", "Find an author or book", "let one be typed") { isBeingWritten() }
        differs("G4", "−", null, "the dash of a half-ticked box is drawn, not written; the box says it is half ticked")
        tapping("G4", "Roger Zelazny", "show the books") { sees("G4", "The Courts of Chaos") }
        tapping("G4", "Julia Donaldson", "show the books") { sees("G4", "The Gruffalo") }
        tapping("G4", "Agatha Christie", "hide the books") { !exists("Nemesis") }
        tapping("G4", "Виктор Пелевин", "show the books") { sees("G4", "Омон Ра") }
    }

    private fun doneAndNot() {
        at("G12", DrawnLibrary, DrawnTaste) {
            toTaste()
            tap("G1", "Bring my history")
            tap("G2", "412 books")
        }
        differs(
            "G12",
            "251 books shape your suggestions.161 are kept out.",
            "251 books shape your suggestions.\n161 are kept out.",
            "the list of texts has lost the new line that is in the drawing"
        )
        tapping("G12", "238 found in our catalogues", "list them") { sees("G12", "The Guns of Avalon") }
        tapping("G12", "6 not recognised", "list them") { sees("G12", "Children's author 50") }

        from("G12", "G5", "7 need a look")
        tapping("G5", "Yes, next", "ask about the next") { sees("G5", "Check 6 books") }
        tapping("G5", "Skip, keep it as it is", "ask about the next") { sees("G5", "Check 6 books") }

        from("G1", "G6", "Not my taste", parts = listOf(HasNemesis))
        tapping("G6", "Find a book", "let one be typed") { isBeingWritten() }
        tapping("G6", "Julia Donaldson", "show the books") { sees("G6", "The Gruffalo") }
        tapping("G6", "Bring back", "count them again") { sees("G6", "147 books") }
        tapping("G6", "Bought, never opened", "show the books") { sees("G6", "Crooked House") }
    }

    /** The row, and not the box to tick that is in it. */
    private val row = hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
}
