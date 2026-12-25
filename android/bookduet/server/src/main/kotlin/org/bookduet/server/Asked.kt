package org.bookduet.server

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** How far a question has come: [told] is the last answer, and while [busy] another may follow. */
data class Asked<T>(val told: Told<T>? = null, val busy: Boolean = true) {
    val what: T? get() = told?.what

    /** Nobody answered now, whatever there is from before. */
    val failed: Boolean get() = !busy && told?.old != false
}

/** Says also when no answer is to come any more, which the flow itself only tells by its end. */
fun <T> Flow<Told<T>>.asked(): Flow<Asked<T>> = flow {
    var last = Asked<T>()
    emit(last)
    collect {
        last = Asked(it, busy = it.old)
        emit(last)
    }
    if (last.busy) emit(last.copy(busy = false))
}
