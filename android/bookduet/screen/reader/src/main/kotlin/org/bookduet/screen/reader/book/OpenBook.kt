package org.bookduet.screen.reader.book

import android.content.Context
import android.content.MutableContextWrapper
import android.view.View
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.library.ShelfBook
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.screen.reader.file.CantOpen
import org.bookduet.screen.reader.file.Why
import org.bookduet.screen.reader.look.Markers
import org.bookduet.screen.reader.look.asWritten
import org.bookduet.screen.reader.page.BookFiles
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.page.Page
import org.bookduet.screen.reader.page.PageGone
import org.bookduet.screen.reader.page.ToPage
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Copy
import org.bookduet.store.Place

/**
 * One open book, for all the screens about it: the page, its contents, a search and the notes. It outlives each of
 * them, so that the way back to the page is at once; [Desk] closes it when the last one is gone. For the main thread.
 */
@Suppress("TooManyFunctions") // One for each thing the page says or is told.
class OpenBook internal constructor(
    val work: Long,
    private val parts: Parts,
    private val scope: CoroutineScope
) {
    private val now = MutableStateFlow(BookNow())
    private val heard = MutableSharedFlow<FromPage>(extraBufferCapacity = Unheard)
    private val shownPage = MutableStateFlow<Page?>(null)
    private val frame = MutableStateFlow<Frame?>(null)
    private val base = MutableContextWrapper(parts.context)
    private val questions = AtomicInteger()
    private var opening: Job? = null
    private var files: BookFiles? = null
    private var shownBy = 0
    private var waiting: ToPage? = null
    private val spots = Spots()
    private val pace = Pace(parts.settings, parts.clock)

    val state: StateFlow<BookNow> = now

    /** Whether the page itself is on the trail, and not only its contents or a search. */
    var isBeingRead = false

    /** What the page says about the reader's finger. */
    val touches: SharedFlow<FromPage> = heard
    val view: Flow<View?> = shownPage.map { it?.view }

    val marks = BookMarks(work, parts.marks, parts.clock, scope, this)
    val search = BookSearch(scope, this)
    private val look = PageDress(parts.settings, parts.fonts)

    val twoPages = TwoPagesChoice(work, parts.readings, parts.settings)
    val places = BookPlaces(work, parts, scope, now, this)

    init {
        scope.launch { places.keep() }
        scope.launch { keepDressed() }
        scope.launch { parts.shelf.book(work).collect { book -> now.update { it.copy(book = book) } } }
    }

    // ---- Opening

    /** Opens the book, at [at] when it is given. [copy] is the reader's wish; without one it is the last one read. */
    fun open(copy: Long? = null, at: String? = null) {
        if (opening != null && (copy == null || copy == now.value.copy?.id)) {
            at?.let { go(To.Cfi(it)) }
            return
        }
        opening?.cancel()
        opening = scope.launch {
            now.update { BookNow(book = it.book) }
            try {
                show(copy, at)
            } catch (problem: CantOpen) {
                fail(problem.why)
            } catch (_: SourceProblem) {
                fail(Why.NoAnswer)
            } catch (_: IOException) {
                fail(Why.NoAnswer)
            }
        }
    }

    fun tryAgain() {
        opening?.cancel()
        opening = null
        open()
    }

    private suspend fun show(wish: Long?, at: String?) {
        val book = parts.shelf.book(work).first() ?: throw CantOpen(Why.Gone)
        val mine = places.mine()
        val copy = copyToRead(book.copies, wish ?: mine?.copy) ?: throw CantOpen(Why.OnlyAudio)
        close(files)
        val opened = parts.opener.open(here(copy), book.work.title).also { files = it }
        now.update {
            BookNow(book, copy, length = printed(book.work.pages, copy)?.let { pages -> Length(0, pages) })
        }
        coroutineScope {
            launch { places.watchOthers(mine) }
            keepShown(opened, start(mine, book, copy, at))
        }
    }

    private suspend fun here(copy: Copy): String =
        (parts.saver.here(copy) as? Opened.Here)?.address ?: throw CantOpen(Why.Gone)

    /** Where to open the book: the exact place when it is one in this [copy], else about as far as it was read. */
    private fun start(mine: Place?, book: ShelfBook, copy: Copy, at: String?): Start {
        if (at != null) return Start(at, null)
        val exact = mine?.takeIf { it.copy == null || it.copy == copy.id }?.at
        return Start(exact, mine?.fraction ?: book.reading?.fraction?.takeIf { it < 1 })
    }

    private class Start(val cfi: String?, val fraction: Double?)

    /** Android may take the page away: then another is opened where the reader was. */
    private suspend fun keepShown(opened: BookFiles, start: Start) {
        while (true) {
            try {
                val spot = now.value.spot
                listen(opened, spot?.cfi ?: start.cfi, spot?.start ?: start.fraction)
            } catch (_: PageGone) {
                pace.interrupted()
            }
        }
    }

    private fun printed(pages: Int?, copy: Copy) = copy.pages ?: pages

    private suspend fun listen(opened: BookFiles, cfi: String?, fraction: Double?) {
        val page = parts.pages.page(base, parts.fonts)
        shownPage.value = page
        try {
            page.says.collect { said ->
                if (said == FromPage.Ready) {
                    val dress = look.dresses(frame.filterNotNull(), columns()).first()
                    page.tell(dress.style)
                    page.tell(
                        ToPage.Open(page.serve(opened), opened.format.wire, dress.text, cfi?.takeIf(::isCfi), fraction)
                    )
                } else {
                    hear(said)
                }
            }
        } finally {
            shownPage.value = null
            page.close()
        }
    }

    private fun fail(why: Why) = now.update { it.copy(stage = Stage.Failed(why)) }

    // ---- What the page says

    private fun hear(said: FromPage) {
        when (said) {
            is FromPage.Opened -> opened(said)
            is FromPage.Measured -> measured(said)
            is FromPage.Moved -> moved(said)
            is FromPage.Failed -> failed(said)
            else -> heard.tryEmit(said)
        }
    }

    private fun opened(said: FromPage.Opened) {
        now.update { before ->
            before.copy(
                stage = Stage.Open,
                pictures = said.fixedLayout,
                rightToLeft = said.dir == "rtl",
                chapters = said.toc.map { Chapter(it.id, it.label, it.href, it.depth) }
            )
        }
        tell(ToPage.Measure)
        marks.draw()
        waiting?.let(::move)
    }

    private fun measured(said: FromPage.Measured) = now.update { before ->
        val places = said.places.associate { it.id to it.at }
        val printed = before.copy?.let { printed(before.book?.work?.pages, it) }
        before.copy(
            chapters = before.chapters.map { it.copy(at = places[it.id]) },
            length = Length(said.characters, if (before.pictures) said.starts.size else printed),
            spot = spots.measured(said, before)
        )
    }

    private fun moved(said: FromPage.Moved) {
        val before = now.value
        val spot = spots.moved(said, before)
        // When the reader has read on, the question about the other device is answered.
        now.update {
            it.copy(
                spot = spot,
                elsewhere = it.elsewhere?.takeUnless { place -> said.userMove || !place.isBeyond(spot.start) },
                wayBack = it.wayBack.turned(said.userMove)
            )
        }
        scope.launch { pace.turned(before.spot.takeIf { said.userMove }, spot, before.length?.characters ?: 0) }
    }

    private fun BookNow.WayBack?.turned(byReader: Boolean) =
        if (byReader) this?.copy(turns = turns + 1)?.takeIf { it.turns < AFewPages } else this

    private fun failed(said: FromPage.Failed) {
        when {
            said.code == "unsupported_engine" -> fail(Why.OldWebView)
            now.value.stage != Stage.Opening -> Unit
            "protected" in said.message -> fail(Why.Protected)
            else -> fail(Why.Damaged)
        }
    }

    // ---- Moving about

    sealed interface To {
        data class Cfi(val cfi: String) : To

        data class Part(val href: String) : To

        data class Fraction(val fraction: Double) : To

        /** Outlined on the page, unlike [Cfi]. */
        data class Found(val cfi: String) : To
    }

    fun clearSelection() = tell(ToPage.ClearSelection)

    fun closeNote() = tell(ToPage.CloseNote)

    fun next() = tell(ToPage.Next)

    fun back() = tell(ToPage.Back)

    fun go(to: To) = move(
        when (to) {
            is To.Cfi -> ToPage.GoTo(cfi = to.cfi)
            is To.Part -> ToPage.GoTo(href = to.href)
            is To.Fraction -> ToPage.GoTo(fraction = to.fraction)
            is To.Found -> ToPage.ShowFound(to.cfi)
        }
    )

    /** Goes far away, and remembers the way back: from [from], or from the page that is shown. */
    fun leap(to: To, from: BookNow.WayBack? = now.value.run { spot?.let { BookNow.WayBack(it.cfi, page) } }) {
        now.update { it.copy(wayBack = from) }
        go(to)
    }

    fun goBack() {
        val back = now.value.wayBack ?: return
        now.update { it.copy(wayBack = null) }
        go(To.Cfi(back.cfi))
    }

    /** Keeps the page with a voice that says the sentence at [cfi], as a range; null when it says none. */
    fun follow(cfi: String?) = tell(ToPage.Voice(cfi?.takeIf(::isCfi), Markers.first().asWritten()))

    /** Android lays nothing out that isn't on the screen: until the page is there again, it can't go anywhere. */
    private fun move(message: ToPage) {
        if (shownBy > 0 && now.value.stage == Stage.Open) {
            waiting = null
            tell(message)
        } else {
            waiting = message
        }
    }

    internal fun tell(message: ToPage) {
        shownPage.value?.tell(message)
    }

    /** How far into the book each of [cfis] is. */
    internal suspend fun where(cfis: List<String>): Map<String, Double> {
        val number = questions.incrementAndGet()
        tell(ToPage.Where(number, cfis))
        return heard.first { it is FromPage.Where && it.asked == number }.let { (it as FromPage.Where).places }
    }

    // ---- On the screen

    /** The page is on [screen], until [leave]. While one screen makes way for the next, it may be on both. */
    fun enter(screen: Context) {
        base.baseContext = screen
        shownBy++
        if (now.value.stage == Stage.Open) waiting?.let(::move)
    }

    fun leave() {
        if (--shownBy == 0) base.baseContext = parts.context
    }

    /** What the page has to fit in with. */
    fun fit(new: Frame) {
        frame.value = new
    }

    private suspend fun keepDressed() = look.dresses(frame.filterNotNull(), columns()).collect { dress ->
        val before = now.value
        now.update { it.copy(columns = dress.style.columns) }
        if (before.stage != Stage.Open) return@collect
        tell(dress.style)
        tell(ToPage.Restyle(dress.text))
        // A book of pictures is laid out once and for all when it is opened.
        if (before.pictures && before.columns != dress.style.columns) again()
    }

    private fun again() {
        val at = now.value.spot?.cfi
        val copy = now.value.copy?.id
        opening?.cancel()
        opening = null
        open(copy, at)
    }

    private fun columns() = combine(twoPages.state, frame.filterNotNull()) { two, frame ->
        if (two.on && frame.wide) 2 else 1
    }.distinctUntilChanged()

    internal fun close() {
        places.rest()
        scope.cancel()
        close(files)
    }

    private fun close(files: BookFiles?) {
        this.files = null
        parts.scope.launch { files?.close() }
    }

    private companion object {
        const val Unheard = 64
        const val AFewPages = 3
    }
}

internal fun isCfi(at: String) = at.startsWith("epubcfi(")
