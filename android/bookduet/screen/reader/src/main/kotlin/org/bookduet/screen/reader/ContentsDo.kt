package org.bookduet.screen.reader

import org.bookduet.nav.ContentsPart
import org.bookduet.store.Mark

/** What can be done on E5 and E15. */
internal class ContentsDo(
    val open: (ContentsPart) -> Unit,
    val chapter: (href: String) -> Unit,
    val mark: (Mark) -> Unit,
    val remove: (Mark) -> Unit,
    val share: () -> Unit,
    val back: () -> Unit
)
