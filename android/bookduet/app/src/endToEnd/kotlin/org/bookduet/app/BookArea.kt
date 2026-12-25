package org.bookduet.app

import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnNarrators
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.GuardFetched
import org.bookduet.app.world.GuardInShops
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.PiHeard
import org.bookduet.app.world.ReadLately
import org.bookduet.app.world.work
import org.bookduet.nav.To

object BookArea : Area('D') {

    override val notBuilt = "D2 D3 D9 D10"

    init {
        walkFrom("B2", "D1", ReadLately) { tap("B2", "Белая гвардия") }
        walkFrom("B2", "D5", ReadLately, PiHeard) {
            tap("B2", "Жизнь Пи")
            expect("D1")
            tap("D1", "[more menu]")
            expect("D6")
            tap("D6", "Mark as finished")
        }
        from("D1", "D6", "[more menu]", parts = listOf(GuardFetched))
        from("D1", "D7", "About this book")
        from("D1", "D11", "Book", parts = listOf(GuardInShops))

        tapping("D6", "Not my taste", "keep it out of suggestions") { reading("Белая гвардия")?.notMyTaste == true }
        tapping("D6", "Remove from this phone", "take the server's file from the phone") {
            runBlocking { world.database.books().copies(world.work("Белая гвардия")) }
                .none { it.source == HomeServer.Id && it.saved != null }
        }
        listOf("Length", "First published", "Language").forEach { label ->
            tapping("D7", label, "copy it") { soon { exists("Copied") } }
        }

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
