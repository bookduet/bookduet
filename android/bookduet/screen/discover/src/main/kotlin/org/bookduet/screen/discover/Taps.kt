package org.bookduet.screen.discover

import org.bookduet.library.ShelfBook
import org.bookduet.nav.To

/** What a tap on a book in a row does. */
internal data class RowTaps(
    /** Whether the rows are of the reader's own books only. */
    val yours: Boolean,
    val onOpen: (Suggestion) -> Unit,
    /** Asks why it is there. */
    val onWhy: (SuggestionRow, Suggestion) -> Unit,
    val go: (To) -> Unit
)

/** What one can do with the free books. */
internal data class FreeTaps(
    val onOpen: (Suggestion) -> Unit,
    val onAsk: ((FreeAsk) -> FreeAsk) -> Unit,
    /** The end of the list is on the screen. */
    val onMore: () -> Unit,
    val go: (To) -> Unit
)

/** What one can do while searching everything. */
data class SearchTaps(
    val onType: (String) -> Unit,
    val onOpen: (Suggestion) -> Unit,
    val go: (To) -> Unit,
    val onRemember: (String) -> Unit,
    val onForget: (String) -> Unit,
    /** Looks for the words in the reader's browser. */
    val onElsewhere: (String) -> Unit,
    /** One of the reader's own is on the screen. */
    val onSeen: (ShelfBook) -> Unit
)
