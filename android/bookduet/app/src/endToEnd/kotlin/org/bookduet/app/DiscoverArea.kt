package org.bookduet.app

object DiscoverArea : Area('C') {

    override val notBuilt = "C1 C2 C3 C4 C5 C6 C7 C8 C9 C10 C11 C13"

    init {
        // The message is the same after everything that can be undone. The country is one such thing.
        over("C12", under = "C2")
        walkFrom("H6", "C12") {
            tap("H6", "Change")
            tap("H13", "France")
        }
        differs("C12", "Hidden from suggestions", "Country for shops: France", "It says what was done.")
        tapping("C12", "Hidden from suggestions", "put the message away") { !exists("Country for shops: France") }
        tapping("C12", "Undo", "take it back") { sees("H6", "Taken from your phone") }
    }
}
