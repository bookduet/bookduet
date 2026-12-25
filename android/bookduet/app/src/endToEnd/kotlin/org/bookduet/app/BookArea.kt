package org.bookduet.app

import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnNarrators
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.work
import org.bookduet.nav.To

object BookArea : Area('D') {

    override val notBuilt = "D1 D2 D3 D5 D6 D7 D9 D10 D11"

    init {
        at("D4", DrawnLibrary, DrawnVoices, DrawnNarrators) {
            open(To.Narrators(runBlocking { world.work("Белая гвардия") }))
        }

        at("D8", DrawnLibrary, DrawnVoices) {
            open(To.AiVoice(runBlocking { world.work("Белая гвардия") }))
            // The first chapter is made at once, the second one takes its time.
            tap("D8", "Save")
            sees("D8", "Saved")
            tap("D8", "Save")
            sees("D8", "Being made, 40%")
        }
        listOf("Глава 1", "Глава 2", "Глава 3").forEach { chapter ->
            tapping("D8", chapter, "read it aloud") { sees("D8", "Playing") }
        }
        tapping("D8", "Stop", "end the making") { !exists("Being made, 40%") }
        tapping("D8", "Save", "ask for the chapter") { sees("D8", "Waiting for its turn") }
        tapping("D8", "Save the whole book", "ask for the rest") { sees("D8", "Waiting for its turn") }
    }
}
