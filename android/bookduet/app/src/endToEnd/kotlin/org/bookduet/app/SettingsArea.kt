package org.bookduet.app

object SettingsArea : Area('H') {

    override val notBuilt = "H1 H2 H3 H4 H5 H6 H7 H8 H9 H10 H11 H12"

    init {
        from("F1", "H13", "Listening", "Skip back")
    }
}
