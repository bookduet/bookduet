package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bookduet.store.Connections

/** How the reader last sorted and filtered their library. It is kept, except the text they looked for. */
@SingleIn(AppScope::class)
@Inject
class ShownBooks(private val settings: Settings, connections: Connections) {
    private val one = Mutex()

    /** A source that was removed is no longer chosen: it would leave an empty library behind. */
    val shown: Flow<Shown> = combine(settings.of(Chosen), connections.all()) { shown, connected ->
        shown.copy(sources = shown.sources intersect connected.map { it.id }.toSet())
    }

    /** What the reader looks for now. It goes when they leave the library. */
    val text = MutableStateFlow("")

    /**
     * Each change starts from the one before it, also when two are asked for at once. It counts also when the sheet
     * is closed right after it.
     */
    suspend fun change(how: (Shown) -> Shown) =
        withContext(NonCancellable) { one.withLock { settings.set(Chosen, how(shown.first())) } }

    internal companion object {
        private const val From = "from "
        private const val Rated = "rated "
        private val switches = listOf(
            Switch("saved", Shown::saved) { copy(saved = true) },
            Switch("audio", Shown::audio) { copy(audio = true) },
            Switch("unread", Shown::unread) { copy(unread = true) },
            Switch("finished", Shown::finished) { copy(finished = true) },
            Switch("not my taste", Shown::notMyTaste) { copy(notMyTaste = true) }
        )

        /** One word on each line: the order, what is switched on, and the sources. */
        val Chosen = Choice(
            "library.shown",
            Shown(),
            write = { shown ->
                (
                    listOf(shown.order.name) + switches.filter { it.isOn(shown) }.map { it.word } +
                        listOfNotNull(shown.rated?.let { Rated + it }) + shown.sources.map { From + it }
                    ).joinToString("\n")
            },
            read = { text ->
                val words = text.lines()
                val order = Order.entries.find { it.name == words.first() } ?: Order.Opened
                switches.filter { it.word in words }.fold(Shown(order)) { shown, switch -> switch.on(shown) }
                    .copy(
                        sources = words.filter { it.startsWith(From) }.map { it.removePrefix(From) }.toSet(),
                        rated = words.find { it.startsWith(Rated) }?.removePrefix(Rated)?.toDoubleOrNull()
                    )
            }
        )
    }

    private class Switch(val word: String, val isOn: (Shown) -> Boolean, val on: Shown.() -> Shown)
}
