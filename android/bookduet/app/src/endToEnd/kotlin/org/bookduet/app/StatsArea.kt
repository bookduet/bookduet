package org.bookduet.app

import org.bookduet.app.world.DrawnDownloads
import org.bookduet.app.world.DrawnLibrary

object StatsArea : Area('F') {

    override val notBuilt = "F1 F2 F3 F4 F5 F6 F8 F9 F10 F11 F13"

    init {
        at("F1") { tab("More") }
        from("F1", "F12", "Help and about")
        from("F1", "F7", "Downloads", parts = listOf(DrawnLibrary, DrawnDownloads))
        tapping("F12", "Licences", "list what the app contains") { soon { exists("Apache License 2.0") } }
    }
}
