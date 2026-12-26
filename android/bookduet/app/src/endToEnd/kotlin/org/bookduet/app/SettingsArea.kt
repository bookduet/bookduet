package org.bookduet.app

import org.bookduet.app.world.CopyInFile
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.KnownShops
import org.bookduet.app.world.LastCopy
import org.bookduet.app.world.TwoDictionaries
import org.bookduet.app.world.dictionaries
import org.bookduet.app.world.serves
import org.bookduet.nav.To

object SettingsArea : Area('H') {

    init {
        arriving("H1", To.Settings, DrawnLibrary)
        from("H1", "H2", "Look")
        from("H1", "H3", "Page", parts = listOf(TwoDictionaries))
        from("H1", "H4", "Listening", parts = listOf(DrawnVoices))
        from("H1", "H5", "Notifications")
        from("H1", "H6", "Language and country", parts = listOf(KnownShops))
        from("H1", "H7", "Privacy")
        from("H1", "H8", "Back up and restore", parts = listOf(LastCopy, CopyInFile))
        from("H3", "H9", "Font")
        from("H3", "H10", "Tap zones")
        from("H3", "H12", "Dictionary")
        tapping("H10", "Try it here", "say what a tap does there") { sees("H10", "A tap there: Menu") }
        words()
        from("H4", "H13", "Skip back")
        walkFrom("H4", "H11") {
            tap("H4", "Choose voices")
            // They come a moment later, and move what is under them.
            listOf("Дмитрий", "Phone voice 1").forEach { check(sees("H11", it)) { "No voice \"$it\"" } }
        }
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
