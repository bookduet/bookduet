package org.bookduet.screen.reader.book

import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Listening
import org.bookduet.library.Playing
import org.bookduet.screen.reader.page.ToPage

/**
 * The voice that reads the open book aloud, and the page that goes with it: sentence by sentence, or as far as a
 * narrator is who doesn't know the text. When the reader turns away the page stays there, until they are back.
 */
@Suppress("TooManyFunctions") // One for each thing the reader, the page or the player does.
class BookVoice internal constructor(
    private val work: Long,
    private val listening: Listening,
    scope: CoroutineScope,
    private val book: OpenBook
) {
    private val on = MutableStateFlow(false)
    private val held = MutableStateFlow(false)

    /** The reader has gone elsewhere, which may be on the same page. */
    private val left = MutableStateFlow(false)
    private val shown = MutableStateFlow(true)
    private var isDrawn = false

    /** Where the page was last sent for a narrator: it may count a little differently and not show that. */
    private var sentTo: Double? = null

    /** Null while something else is heard, or nothing. */
    val playing: StateFlow<Playing?> =
        listening.now.map { it?.takeIf { now -> now.work == work } }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The reader listens here. It goes on in a pause, until they turn a page themselves. */
    val isOn: StateFlow<Boolean> = on

    val isAway: StateFlow<Boolean> = combine(on, left, shown) { on, left, shown -> on && left && !shown }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Whether something is heard now. It keeps the place then, not the page. */
    internal val reads: Boolean get() = playing.value?.paused == false

    init {
        scope.launch {
            var before: Playing? = null
            playing.collect { now ->
                // Once, when it starts: the reader may have ended it since.
                if (now?.paused == false && before?.paused != false) on.value = true
                if (now == null && before != null) on.value = false
                before = now
            }
        }
        scope.launch {
            combine(playing, on, held, book.state.map { it.stage }) { _, _, held, _ -> heard() to held }
                .distinctUntilChanged().collect { follow() }
        }
    }

    /** The reader wants to listen, which may take a moment. */
    fun start() {
        on.value = true
        left.value = false
    }

    /** The reader wants the page alone. */
    fun end() {
        on.value = false
    }

    fun comeBack() {
        on.value = true
        left.value = false
        book.forgetWayBack()
        sentTo = null
        follow()
    }

    /** Whether the page has to stay where it is, as while words on it are selected. */
    fun hold(still: Boolean) {
        held.value = still
    }

    /** The place that was tapped, when a voice reads another sentence just now. */
    suspend fun otherSentence(x: Double, y: Double): String? =
        if (reads && heard() is OpenBook.To.Cfi) book.wordAt(x, y)?.takeIf { !it.spoken }?.cfi else null

    suspend fun readFrom(cfi: String) {
        val fraction = book.where(listOf(cfi))[cfi] ?: book.state.value.spot?.start ?: 0.0
        start()
        listening.playFrom(work, cfi, fraction, book.state.value.copy?.id)
    }

    // ---- The page

    internal fun leave() {
        left.value = true
        sentTo = null
        if (playing.value?.paused == true) on.value = false
    }

    /** The page has moved, or was measured. */
    internal fun moved(byReader: Boolean) {
        if (byReader) leave()
        show(heard(), goThere = false)
    }

    /** A page on its way elsewhere speaks of what it leaves. It is asked again when it is there. */
    internal fun isShown(isIt: Boolean) {
        if (book.isGoing) return
        shown.value = isIt
        if (isIt) left.value = false
    }

    internal fun follow() = show(heard(), goThere = !left.value && !held.value)

    private fun heard(): OpenBook.To? {
        val now = playing.value?.takeIf { on.value && book.state.value.stage == BookNow.Stage.Open } ?: return null
        val isOfThisCopy = now.textOf == null || now.textOf == book.state.value.copy?.id
        val sentence = now.sentence?.takeIf { isOfThisCopy && isCfi(it) }
        if (sentence != null) return OpenBook.To.Cfi(sentence)
        return now.ofMillis?.takeIf { it > 0 }?.let { OpenBook.To.Fraction(now.atMillis.toDouble() / it) }
    }

    private fun show(what: OpenBook.To?, goThere: Boolean) {
        if (!book.isOnScreen) return
        if (what is OpenBook.To.Cfi) {
            book.tell(ToPage.Voice(what.cfi, book.accent, goThere))
            isDrawn = true
        } else if (isDrawn) {
            book.tell(ToPage.Voice(null))
            isDrawn = false
        }
        if (what is OpenBook.To.Fraction) show(what.fraction, goThere)
    }

    private fun show(fraction: Double, goThere: Boolean) {
        val now = book.state.value
        val spot = now.spot?.takeIf { now.isMeasured } ?: return
        isShown(fraction >= spot.start && (fraction < spot.end || spot.atEnd))
        val hasJustGone = sentTo?.let { abs(it - fraction) < (spot.end - spot.start) / 2 } == true
        if (shown.value) {
            sentTo = null
        } else if (goThere && !hasJustGone) {
            sentTo = fraction
            book.tell(ToPage.GoTo(fraction = fraction))
        }
    }
}
