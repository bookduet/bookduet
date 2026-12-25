package org.bookduet.screen.home

import org.bookduet.library.ShelfBook
import org.bookduet.store.Work

/** What a tap on Home does. */
data class HomeTaps(
    val onSearch: () -> Unit,
    val onCheck: () -> Unit,
    val onOpen: (Long) -> Unit,
    val onListen: (ShelfBook) -> Unit,
    val onRead: (Long) -> Unit,
    val onSeen: (List<Work>) -> Unit
)
