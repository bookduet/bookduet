package org.bookduet.screen.book

import org.bookduet.store.Copy

/** What a tap on the page of a book does. */
data class BookTaps(
    val onOpen: (listen: Boolean) -> Unit,
    val onScore: () -> Unit,
    val onEditions: () -> Unit,
    val onNarrators: () -> Unit,
    val onSave: (Copy) -> Unit,
    val onDownloads: () -> Unit,
    val onFinished: () -> Unit,
    val onAbout: () -> Unit,
    val onMenu: () -> Unit,
    val onBack: () -> Unit
)

/** What the menu of a book does. */
data class MenuTaps(
    val onDevices: () -> Unit,
    val onAddToList: () -> Unit,
    val onFinish: (Boolean) -> Unit,
    val onTime: () -> Unit,
    val onEditions: () -> Unit,
    val onRefuse: (Boolean) -> Unit,
    val onRemove: () -> Unit
)
