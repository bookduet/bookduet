package org.bookduet.server

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce

/**
 * Holds what [isUnfinished] back for a moment. When the rest is quick, the screen shows it at once and nothing moves
 * from under the reader's finger.
 */
@OptIn(FlowPreview::class)
fun <T> Flow<T>.settled(isUnfinished: (T) -> Boolean): Flow<T> =
    debounce { if (isUnfinished(it)) 1.seconds else Duration.ZERO }
