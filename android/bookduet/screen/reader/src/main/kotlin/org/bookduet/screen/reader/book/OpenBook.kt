package org.bookduet.screen.reader.book

import android.content.Context
import android.content.MutableContextWrapper
import android.view.View
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Hearing
import org.bookduet.library.ShelfBook
import org.bookduet.library.toRead
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.file.CantOpen
import org.bookduet.file.Why
import org.bookduet.screen.reader.look.asWritten
import org.bookduet.file.BookFiles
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
    private var wanted = Wanted(null, null, isLeap = false)

    /** Whether the page that is there has shown something. */
    private var works = false
    private var files: BookFiles? = null

    /** How many screens show the page. */
    private val shownBy = MutableStateFlow(0)

    /** Where the reader has sent the page, until it says that it is there. */
    private val goal = MutableStateFlow<ToPage?>(null)
    private val spots = Spots()
    private val pace = Pace(parts.settings, parts.clock)

    val state: StateFlow<BookNow> = now

    /** Whether the page itself is on the trail, and not only its contents or a search. */
    var isBeingRead = false

    /** What the page says about the reader's finger. */
    val touches: SharedFlow<FromPage> = heard
    val view: Flow<View?> = shownPage.map { it?.view }

    /**
     * Whether it can be listened to. Null until that is known, and asked again once the file is open, or when the
     * reader is back from Android's settings.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val hearing: StateFlow<Hearing?> = now.map { it.openCopy }.distinctUntilChanged()
        .flatMapLatest { parts.aloud.of(work, open = it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(), null)

    val marks = BookMarks(work, parts.marks, parts.clock, scope, parts.scope, this)
    val search = BookSearch(scope, this)
    private val look = PageDress(parts.settings, parts.fonts)

    val twoPages = TwoPagesChoice(work, parts.readings, parts.settings)
    val voice = BookVoice(work, parts.listening, scope, this)
    val places = BookPlaces(work, parts, scope, now, this)

    init {
        scope.launch { places.keep() }
        scope.launch { keepDressed() }
        scope.launch { parts.shelf.book(work).collect { book -> now.update { it.copy(book = book) } } }
    }

    // ---- Opening

    /** Opens the book, at [at] when it is given. [copy] is the reader's wish; without one it is the last one read. */
    fun open(copy: Long? = null, at: String? = null) {
        if (opening == null ||
            copy != null && copy != now.value.copy?.id
        ) return open(Wanted(copy, at, isLeap = at != null))
        if (at != null) leap(To.Cfi(at))
    }

    /** [isLeap] when [at] leads the reader away from where they were. */
    private class Wanted(val copy: Long?, val at: String?, val isLeap: Boolean)

    private fun open(new: Wanted, cameFrom: CameFrom? = null) {
        wanted = new
        opening?.cancel()
        opening = scope.launch {
            now.update { BookNow(book = it.book, columns = it.columns, cameFrom = cameFrom) }
            try {
                show(new)
            } catch (problem: CantOpen) {
                fail(problem.why)
            } catch (_: SourceProblem) {
                fail(Why.NoAnswer)
            } catch (_: IOException) {
                fail(Why.NoAnswer)
            }
        }
    }

    /** Opens the book once more, where the reader is by now. */
    fun tryAgain() {
        val before = now.value
        val here = before.spot?.let { Wanted(before.copy?.id, it.cfi, isLeap = false) }
        open(here ?: wanted, before.cameFrom)
    }

    private suspend fun show(wanted: Wanted) {
        val book = parts.shelf.book(work).first() ?: throw CantOpen(Why.Gone)
        val mine = places.mine()
        val copy = book.copies.toRead(last = wanted.copy ?: mine?.copy).firstOrNull() ?: throw CantOpen(Why.OnlyAudio)
        close(files)
        val opened = parts.opener.open(here(copy), book.work.title).also { files = it }
        now.update {
            val length = printed(book.work.pages, copy)?.let { pages -> Length(0, pages) }
            val from = mine?.takeIf { wanted.isLeap }?.let(::CameFrom)
            BookNow(book, copy, length = length, columns = it.columns, cameFrom = it.cameFrom ?: from)
        }
        coroutineScope {
            launch { places.watchOthers(mine) }
            keepShown(opened, start(mine, book, copy, wanted.at))
        }
    }

    private suspend fun here(copy: Copy): String =
        (parts.saver.here(copy) as? Opened.Here)?.address ?: throw CantOpen(Why.Gone)

    /** Where to open the book: the exact place when it is one in this [copy], else about as far as it was read. */
    private fun start(mine: Place?, book: ShelfBook, copy: Copy, at: String?): Start {
        if (at != null) return Start(at, null)
        return Start(exact(mine, copy), mine?.fraction ?: book.reading?.fraction?.takeIf { it < 1 })
    }

    private class Start(val cfi: String?, val fraction: Double?)

    /**
     * Android may take the page away: then another is opened where the reader was, once there is a screen to lay it out
     * on. When that one goes too, before it has shown anything there, it is the book that the page can't bear.
     */
    private suspend fun keepShown(opened: BookFiles, start: Start) {
        var inVain = 0
        while (inVain < Tries) {
            works = false
            shownBy.first { it > 0 }
            try {
                val spot = now.value.spot
                listen(opened, spot?.cfi ?: start.cfi, spot?.start ?: start.fraction)
            } catch (_: PageGone) {
                pace.interrupted()
                inVain = if (works || !isOnScreen) 0 else inVain + 1
                now.update { it.copy(stage = Stage.Opening) }
            }
        }
        throw CantOpen(Why.Damaged)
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
            is FromPage.VoiceShown -> voice.isShown(said.shown)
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
        goal.value?.let(::move)
        voice.follow()
    }

    private fun measured(said: FromPage.Measured) {
        now.update { before ->
            val places = said.places.associate { it.id to it.at }
            val printed = before.copy?.let { printed(before.book?.work?.pages, it) }
            before.copy(
                chapters = before.chapters.map { it.copy(at = places[it.id]) },
                length = Length(said.characters, if (before.pictures) said.starts.size else printed),
                spot = spots.measured(said, before),
                isMeasured = true
            )
        }
        voice.moved(byReader = false)
    }

    private fun moved(said: FromPage.Moved) {
        works = true
        val before = now.value
        val spot = spots.moved(said, before)
        val hasArrived = said.byHost && isGoing
        val byVoice = said.byHost && !isGoing
        // When the reader has read on, the question about the other device is answered.
        now.update {
            it.copy(
                spot = spot,
                elsewhere = it.elsewhere?.takeUnless { place -> said.turned || !place.isBeyond(spot.start) },
                cameFrom = if (said.turned || byVoice) it.cameFrom?.turned() else it.cameFrom
            )
        }
        if (hasArrived || said.turned) goal.value = null
        scope.launch { pace.turned(before.spot.takeIf { said.turned }, spot, before.length?.characters ?: 0) }
        voice.moved(said.turned)
    }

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

    /** The reader wants to go there. */
    fun go(to: To) {
        voice.leave()
        places.stay()
        move(
            when (to) {
                is To.Cfi -> ToPage.GoTo(cfi = to.cfi)
                is To.Part -> ToPage.GoTo(href = to.href)
                is To.Fraction -> ToPage.GoTo(fraction = to.fraction)
                is To.Found -> ToPage.ShowFound(to.cfi)
            }
        )
    }

    /**
     * Goes far away, and remembers the way back: to [from], or to the page that is shown. A page that was only looked
     * at between two leaps is none to go back to.
     */
    fun leap(to: To, from: Place? = places.here()) {
        now.update { it.copy(cameFrom = it.cameFrom?.takeIf(CameFrom::isNew) ?: from?.let(::CameFrom)) }
        go(to)
    }

    /** The reader is where they want to be. */
    internal fun forgetWayBack() = now.update { it.copy(cameFrom = null) }

    fun goBack() {
        val from = now.value.cameFrom?.place ?: return
        forgetWayBack()
        go(exact(from, now.value.copy)?.let(To::Cfi) ?: To.Fraction(from.fraction))
    }

    /** Android lays nothing out that isn't on the screen: until the page is there again, it can't go anywhere. */
    private fun move(message: ToPage) {
        goal.value = message
        if (isOnScreen && now.value.stage == Stage.Open) tell(message)
    }

    /** Whether the page is still on its way to where the reader sent it, and so not where it says it is. */
    internal val isGoing: Boolean get() = goal.value != null

    /** Waits until the page is there. */
    internal suspend fun arrive(): Spot? {
        goal.first { it == null }
        return now.value.spot
    }

    internal fun tell(message: ToPage) {
        shownPage.value?.tell(message)
    }

    /** How far into the book each of [cfis] is, as far as the page can tell. */
    internal suspend fun where(cfis: List<String>): Map<String, Double> =
        ask<FromPage.Where>({ ToPage.Where(it, cfis) }) { it.asked }?.places.orEmpty()

    /** The word at a point of the page. */
    internal suspend fun wordAt(x: Double, y: Double): FromPage.At? = ask({ ToPage.At(it, x, y) }) { it.asked }

    /** Null when Android has taken the page away meanwhile. */
    private suspend inline fun <reified T : FromPage> ask(
        crossinline question: (Int) -> ToPage,
        crossinline number: (T) -> Int
    ): T? {
        val asked = questions.incrementAndGet()
        val answers = heard.onSubscription { tell(question(asked)) }.filterIsInstance<T>()
        return withTimeoutOrNull(Patience) { answers.first { number(it) == asked } }
    }

    // ---- On the screen

    internal val isOnScreen: Boolean get() = shownBy.value > 0

    /** The app's own colour on the page. */
    internal val accent: String get() = frame.value?.link?.asWritten().orEmpty()

    /** The page is on [screen], until [leave]. While one screen makes way for the next, it may be on both. */
    fun enter(screen: Context) {
        base.baseContext = screen
        shownBy.value++
        if (now.value.stage != Stage.Open) return
        goal.value?.let(::move)
        voice.follow()
    }

    fun leave() {
        if (--shownBy.value == 0) base.baseContext = parts.context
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
        if (before.pictures && before.columns != dress.style.columns) tryAgain()
    }

    private fun columns() = combine(twoPages.state, frame.filterNotNull()) { two, frame ->
        if (two.on && frame.wide) 2 else 1
    }.distinctUntilChanged()

    /** The reader has put the book down for now. */
    fun rest() {
        pace.interrupted()
        places.rest()
    }

    internal fun close() {
        rest()
        scope.cancel()
        close(files)
    }

    private fun close(files: BookFiles?) {
        this.files = null
        parts.scope.launch { files?.close() }
    }

    private companion object {
        const val Unheard = 64
        const val Patience = 5_000L

        /** How many pages one after the other may go before they have shown anything. */
        const val Tries = 2
    }
}

internal fun isCfi(at: String) = at.startsWith("epubcfi(")
