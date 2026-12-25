package org.bookduet.screen.library

import org.bookduet.store.Work

/** What a tap on a book does. While books are ticked, a tap ticks. */
data class BookTaps(val onOpen: (Long) -> Unit, val onTick: (Long) -> Unit, val onSeen: (Work) -> Unit)

/** What can be done with the ticked books. */
data class SelectTaps(
    val onClose: () -> Unit,
    val onAll: () -> Unit,
    val onSave: () -> Unit,
    val onAddToList: () -> Unit,
    val onFinish: () -> Unit,
    val onRefuse: () -> Unit
)
