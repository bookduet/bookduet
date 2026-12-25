package org.bookduet.app

import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.TwoDictionaries
import org.bookduet.app.world.dictionaries
import org.bookduet.app.world.serves
import org.bookduet.nav.To

object SettingsArea : Area('H') {

    override val notBuilt = "H1 H2 H5 H6 H7 H8"

    init {
        at("H3", TwoDictionaries) { open(To.PageSettings) }
        from("H3", "H9", "Font")
        from("H3", "H10", "Tap zones")
        from("H3", "H12", "Dictionary")
        tapping("H10", "Try it here", "say what a tap does there") { sees("H10", "A tap there: Menu") }
        words()
        at("H4", DrawnLibrary, DrawnVoices) { open(To.Listening) }
        from("H4", "H13", "Skip back")
        from("H4", "H11", "Choose voices")
        tapping("H11", "English", "show the voices for it") { isOn("H11", "English") == true }
    }

    private fun words() {
        val offered = "it is the size of the dictionary that is really there"
        differs("H12", "17 MB", "6 MB", offered)
        differs("H12", "24 MB", "34 MB", offered)
        tapping("H12", "Русский толковый", "say what it is made of") { sees("H12", "Made for a test") }
        tapping("H12", "English", "say what it is made of") { sees("H12", "Made for a test") }
        tapping("H12", "English to Russian", "say what it is made of") { sees("H12", "Wiktionary") }
        tapping("H12", "Deutsch", "say what it is made of") { sees("H12", "Wiktionary") }
        tapping("H12", "Remove", "take it from the phone") { dictionaries().resolve("en-en.removed").exists() }
        tapping("H12", "Get", "put it on the phone", { world.serves("en-ru") }) {
            soon { dictionaries().resolve("en-ru").exists() }
        }
    }
}
