package org.bookduet.app

import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnPlace
import org.bookduet.app.world.work
import org.bookduet.nav.To

object LibraryArea : Area('B') {

    override val notBuilt = "B1 B2 B3 B4 B5 B6 B7 B8 B9 B10 B11 B12 B13"

    init {
        at("B13", DrawnLibrary, DrawnPlace) {
            open(To.Player(runBlocking { world.work("Жизнь Пи") }))
            expect("E7")
            tap("E7", "Back")
        }
        tapping("B13", "[pause]", "stop") { sees("B13", "[play]") }
    }
}
