package org.bookduet.screen.home

import org.bookduet.library.ShelfBook
import org.bookduet.nav.To
import org.bookduet.suggestions.Suggestion
import org.bookduet.suggestions.SuggestionRow

/** What a tap on Home does. */
data class HomeTaps(
    val onCheck: () -> Unit,
    val onOpen: (Suggestion) -> Unit,
    /** Asks why a book is in a row, which is of the reader's own books or not. */
    val onWhy: (SuggestionRow, Suggestion, yours: Boolean) -> Unit,
    val onListen: (ShelfBook) -> Unit,
    val onSeen: (List<Piece>) -> Unit,
    val go: (To) -> Unit
)
