package org.bookduet.library

import java.time.Clock
import org.bookduet.store.Reading

/** With the book finished [at], in milliseconds since 1970. */
fun Reading.finished(at: Long, clock: Clock): Reading =
    copy(fraction = 1.0, finishedAt = at, finishedOffset = clock.offsetAt(at))

/** Back to where the reader [was]. At the end of a book there is nothing to go on with. */
fun Reading.openedAgain(was: Double?): Reading =
    copy(fraction = was?.takeIf { it < 1 } ?: 0.0, finishedAt = null, finishedOffset = 0)

/** What the reader made of [before] just now, which is news for the servers if it was about being finished. */
fun Reading.saidSince(before: Reading?, clock: Clock): Reading =
    if ((finishedAt != null) == (before?.finishedAt != null)) this else copy(finishSaidAt = clock.millis())
