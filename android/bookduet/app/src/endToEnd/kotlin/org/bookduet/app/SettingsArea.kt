package org.bookduet.app

import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnVoices
import org.bookduet.nav.To

object SettingsArea : Area('H') {

    override val notBuilt = "H1 H2 H3 H5 H6 H7 H8 H9 H10 H12"

    init {
        at("H4", DrawnLibrary, DrawnVoices) { open(To.Listening) }
        from("H4", "H13", "Skip back")
        from("H4", "H11", "Choose voices")
        tapping("H11", "English", "show the voices for it") { isOn("H11", "English") == true }
    }
}
