package org.bookduet.app

object StatsArea : Area('F') {

    override val notBuilt = "F1 F2 F3 F4 F5 F6 F7 F8 F9 F10 F11 F13"

    init {
        at("F1") { tab("More") }
        from("F1", "F12", "Help and about")
        tapping("F12", "Licences", "list what the app contains") { soon { exists("Apache License 2.0") } }
    }
}
