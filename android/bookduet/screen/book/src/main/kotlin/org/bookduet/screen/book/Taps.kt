package org.bookduet.screen.book

import java.time.LocalDate
import org.bookduet.nav.To
import org.bookduet.store.Connected
import org.bookduet.store.Copy

/** What a tap on the page of a book does. */
data class BookTaps(
    val onOpen: (listen: Boolean) -> Unit,
    val rating: RatingWays,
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

/** Where the line under the title of a book leads. */
data class RatingWays(
    /** What is behind the score, or why there is none. */
    val onBehind: () -> Unit,
    val onSignIn: (Connected) -> Unit,
    val onTurnOn: () -> Unit,
    val isOnline: Boolean = true,
    val today: LocalDate = LocalDate.now()
)

/** What the page behind a score does. */
data class ScoresTaps(
    /** Opens the page of the book at one of the sites. */
    val onSite: (String) -> Unit,
    val onRate: (Int?) -> Unit,
    val onAgain: () -> Unit,
    val onAskAgain: () -> Unit,
    val ways: RatingWays,
    val go: (To) -> Unit,
    val onBack: () -> Unit
)
