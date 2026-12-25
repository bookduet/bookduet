package org.bookduet.app

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performTextInput
import org.bookduet.app.world.DrawnDownloads
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnNotes
import org.bookduet.app.world.ReadingYears

object StatsArea : Area('F') {


    init {
        at("F1", DrawnLibrary, ReadingYears, DrawnNotes) { tab("More") }
        from("F1", "F2", "Last 7 days 5 h 40 min")
        from("F2", "F3", "Month")
        from("F2", "F4", "Year")
        from("F2", "F13", "All")
        from("F2", "F5", "12 days in a row, best 31")
        from("F1", "F6", "Notes and highlights")
        from("F1", "F8", "Finished books")
        from("F2", "F9", "By book")
        from("F4", "F10", "Awards")
        from("F6", "F11", "[share icon]")
        from("F1", "F12", "Help and about")

        tapping("F6", "Search 38 notes", "search") {
            app.onNode(hasSetTextAction() and isFocused()).performTextInput("венера")
            soon { !exists("Но дни и в мирные") } && exists("звезда пастушеская")
        }
        tapping("F9", "3 h 55 so far", "say how much of it was read") { exists("Listened 3 h 55") }
        tapping("F9", "9 days since you began", "say when that was") { exists("since 15 December") }
        tapping("F9", "Белая гвардия", "put the book on top") { exists("2%") && exists("Жизнь Пи") }
        tapping("F9", "Ананасная вода", "put the book on top") { exists("Finished 18 December") }
        tapping("F9", "Nine Princes in Amber", "put the book on top") { exists("Finished 14 December") }
        tapping("F10", "25 books", "say how many are missing") { exists("8 to go") }
        tapping("F11", "One book", "count the notes of one book") { exists("Share 2 notes") }
        at("F7", DrawnLibrary, DrawnDownloads) {
            tab("More")
            tap("F1", "Downloads")
        }
        tapping("F12", "Licences", "list what the app contains") { soon { exists("Apache License 2.0") } }
    }
}
