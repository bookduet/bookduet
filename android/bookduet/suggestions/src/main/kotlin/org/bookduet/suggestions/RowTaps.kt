package org.bookduet.suggestions

import org.bookduet.nav.To

/** What a tap on a book in a row does. */
data class RowTaps(
    /** Whether the rows are of the reader's own books only. */
    val yours: Boolean,
    val onOpen: (Suggestion) -> Unit,
    /** Asks why it is there. */
    val onWhy: (SuggestionRow, Suggestion) -> Unit,
    val go: (To) -> Unit
)
