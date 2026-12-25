package org.bookduet.screen.reader.book

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.ToPage

/** Searches the open book. What was found last is still there when the reader comes back for the next place. */
class BookSearch internal constructor(private val scope: CoroutineScope, private val book: OpenBook) {
    private val finding = MutableStateFlow(Finding())
    private var running: Job? = null
    private var number = 0

    val found: StateFlow<Finding> = finding

    fun find(text: String) {
        if (text == finding.value.text) return
        running?.cancel()
        finding.value = Finding(text)
        val words = text.trim().take(Longest)
        if (words.length < Shortest) return book.tell(ToPage.ClearSearch)
        running = scope.launch {
            // While the reader is still typing.
            delay(Pause)
            book.state.first { it.stage == BookNow.Stage.Open }
            val id = ++number
            launch { collect(id) }
            book.tell(ToPage.Search(id, words))
        }
    }

    private suspend fun collect(id: Int) {
        book.touches.collect { said ->
            if (said is FromPage.Found && said.searchId == id) {
                val hits = said.groups.flatMap { it.results }.map { Finding.Hit(it.cfi, it.pre, it.match, it.post) }
                finding.update { it.copy(hits = it.hits + hits) }
                scope.launch { place(hits) }
            }
            if (said is FromPage.SearchDone && said.searchId == id) finding.update { it.copy(total = said.total) }
        }
    }

    private suspend fun place(hits: List<Finding.Hit>) {
        val places = book.where(hits.map { it.cfi })
        finding.update { now -> now.copy(hits = now.hits.map { it.copy(at = places[it.cfi] ?: it.at) }) }
    }

    private companion object {
        /** As the page takes it. */
        const val Shortest = 2
        const val Longest = 200
        const val Pause = 300L
    }
}
