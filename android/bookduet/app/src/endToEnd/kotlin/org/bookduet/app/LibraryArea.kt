package org.bookduet.app

object LibraryArea : Area('B') {

    override val notBuilt = "B1 B2 B3 B4 B5 B7 B8 B9 B10 B11 B12 B13"

    init {
        from("A4", "B6", "Dune.azw")
    }
}
