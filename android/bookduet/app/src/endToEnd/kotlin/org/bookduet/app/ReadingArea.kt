package org.bookduet.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnPlace
import org.bookduet.app.world.NearTheEnd
import org.bookduet.app.world.work
import org.bookduet.nav.To

object ReadingArea : Area('E') {

    override val notBuilt = "E1 E2 E3 E4 E5 E6 E8 E9 E10 E11 E14 E15 E16"

    init {
        listening()
    }

    private fun listening() {
        at("E7", DrawnLibrary, DrawnPlace) { openPlayer() }
        tapping("E7", "−15", "go back 15 seconds") { sees("E7", "13:5") }
        tapping("E7", "+15", "go forward 15 seconds") { sees("E7", "14:2") }
        tapping("E7", "[pause]", "stop") { sees("E7", "[play]") }
        tapping("E7", "Bookmark", "keep the place") {
            val marks = runBlocking { world.database.marks().of(world.work("Жизнь Пи")).first() }
            marks.singleOrNull()?.run { inAudio && chapter == "Глава 31" } == true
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

    /** The skipping and the marking are there once the file is open. */
    private fun Walker.openPlayer() {
        open(To.Player(runBlocking { world.work("Жизнь Пи") }))
        expect("E7")
        sees("E7", "Глава 31")
    }
}
