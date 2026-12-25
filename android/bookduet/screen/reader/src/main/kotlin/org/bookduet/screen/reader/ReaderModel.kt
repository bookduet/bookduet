package org.bookduet.screen.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Choices
import org.bookduet.library.Listening
import org.bookduet.library.Opinions
import org.bookduet.library.Settings
import org.bookduet.library.Shelf
import org.bookduet.library.sync.Syncing
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Desk
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.look.BottomLine
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.screen.reader.look.Papers
import org.bookduet.screen.reader.look.PhoneBrightness
import org.bookduet.screen.reader.look.VolumeKeys
import org.bookduet.screen.reader.look.Zones
import org.bookduet.screen.reader.look.papers
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.screen.reader.words.Meaning
import org.bookduet.screen.reader.words.Words
import org.bookduet.sources.Saver
import org.bookduet.store.Mark
import org.bookduet.store.Places
import org.bookduet.store.isAudio

/** What a reader uses beside the open book. */
@Suppress("LongParameterList") // Each does one thing the reader can ask for.
@Inject
class ReaderTools(
    val desk: Desk,
    val settings: Settings,
    val listening: Listening,
    val saver: Saver,
    val opinions: Opinions,
    val words: Words,
    val syncing: Syncing,
    val shelf: Shelf,
    val places: Places,
    val clock: Clock
)

/** What the reader has chosen that matters here and now, unlike the look of the page. */
data class Habits(
    val papers: Papers = Papers(Choices.PageInDark.atFirst, Choices.PageInLight.atFirst),
    val zones: Zones = Zones.LeftMenuRight,
    val volume: VolumeKeys = VolumeKeys.Off,
    val bottom: BottomLine = BottomLine.TimeAndPercent,
    val brightness: Double = PhoneBrightness,
    val speed: Double = PageChoices.Speed.atFirst
)

/** Words to write a note about, or a note to change. */
data class Writing(val selected: FromPage.Selected? = null, val mark: Mark? = null, val colour: Int = 0) {
    val quote: String get() = mark?.text ?: selected?.text.orEmpty()
}

/** The page of one book and what is over it at the moment. */
@Suppress("TooManyFunctions") // One for each thing the reader does.
class ReaderModel(place: To.Read, at: String?, private val tools: ReaderTools) : ViewModel() {
    private val work = place.work
    val book: OpenBook = tools.desk.take(work, place.copy, at)
    val now: StateFlow<BookNow> get() = book.state

    val habits: StateFlow<Habits> = combine(
        listOf<Flow<Any>>(
            tools.settings.papers(),
            tools.settings.of(PageChoices.Zone),
            tools.settings.of(PageChoices.Volume),
            tools.settings.of(PageChoices.Bottom),
            tools.settings.of(PageChoices.Brightness),
            tools.settings.of(PageChoices.Speed)
        )
    ) { chosen ->
        var next = 0
        @Suppress("UNCHECKED_CAST")
        fun <T> take(): T = chosen[next++] as T
        Habits(take(), take(), take(), take(), take(), take())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Habits())

    var controls by mutableStateOf(false)
        private set
    var selected by mutableStateOf<FromPage.Selected?>(null)
        private set
    var meanings by mutableStateOf<List<Meaning>?>(null)
        private set
    var writing by mutableStateOf<Writing?>(null)
        private set

    /** An address in the book that leads out of the app: it is opened only when the reader says so. */
    var leaving by mutableStateOf<String?>(null)
    var noteOpen by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set

    /** The brightness while a finger is on the edge. */
    var brightness by mutableStateOf<Double?>(null)
        private set

    /** No page was turned for so long that nobody is reading any more. */
    var awake by mutableStateOf(true)
        private set

    private var watch: Job? = null
    private var colour = 0

    init {
        book.isBeingRead = true
        viewModelScope.launch { book.touches.collect(::touched) }
        viewModelScope.launch { now.collect { stayAwake() } }
        viewModelScope.launch { followVoice() }
        if (place.listen && tools.listening.now.value?.work != work) tools.listening.play(work)
    }

    private fun touched(said: FromPage) {
        stayAwake()
        when (said) {
            is FromPage.Tap -> tapped(said.x)
            is FromPage.Selected -> select(said)
            FromPage.Unselected -> unselect()
            is FromPage.HighlightTap -> change(said.id)
            is FromPage.Link -> leaving = said.href.takeIf { said.external && leadsOut(it) }
            is FromPage.Brightness -> brighten(said)
            FromPage.NoteOpened -> noteOpen = true
            FromPage.NoteClosed -> noteOpen = false
            FromPage.PastEnd -> finish()
            FromPage.Turning -> controls = false
            else -> Unit
        }
    }

    private fun tapped(x: Double) {
        if (controls) {
            controls = false
            return
        }
        when (partOf(x, habits.value.zones, now.value.rightToLeft)) {
            Part.Next -> book.next()
            Part.Back -> book.back()
            Part.Menu -> controls = true
        }
    }

    fun showControls(show: Boolean) {
        controls = show
    }

    fun volumeKey(up: Boolean) {
        if (up == (habits.value.volume == VolumeKeys.UpIsNext)) book.next() else book.back()
    }

    // ---- Selected words

    private fun select(words: FromPage.Selected) {
        val same = selected?.text == words.text
        selected = words
        controls = false
        if (same) return
        meanings = null
        viewModelScope.launch {
            val found = if (words.text.count(Char::isWhitespace) < LongestPhrase) {
                tools.words.find(words.text, now.value.book?.work?.language)
            } else {
                emptyList()
            }
            if (selected?.text == words.text) meanings = found
        }
    }

    private fun unselect() {
        selected = null
        meanings = null
    }

    fun clearSelection() = book.clearSelection()

    fun highlight(words: FromPage.Selected) {
        viewModelScope.launch { book.marks.highlight(words, colour) }
        clearSelection()
    }

    fun write(words: FromPage.Selected) {
        writing = Writing(selected = words, colour = colour)
    }

    private fun change(mark: String) {
        val found = book.marks.all.value.find { it.id == mark } ?: return
        writing = Writing(mark = found, colour = found.colour)
    }

    fun save(what: Writing, note: String, chosen: Int) {
        colour = chosen
        val text = note.trim().ifEmpty { null }
        viewModelScope.launch {
            what.mark?.let { book.marks.change(it, text, chosen) }
            what.selected?.let { book.marks.highlight(it, chosen, text) }
        }
        stopWriting()
    }

    fun stopWriting() {
        writing = null
        clearSelection()
    }

    // ---- Listening

    private suspend fun followVoice() = combine(now, tools.listening.now) { now, playing ->
        playing?.takeIf { it.work == work && now.stage == BookNow.Stage.Open }?.sentence
    }.distinctUntilChanged().collect(book::follow)

    /** From the page, or from the words that were selected on it. The place in the audio is where the text is. */
    fun listen(from: FromPage.Selected? = null) {
        val audio = now.value.book?.copies?.firstOrNull { it.isAudio }
        val fraction = now.value.spot?.start?.takeIf { from != null }
        tools.listening.play(
            work,
            atMillis = audio?.minutes?.let { all -> fraction?.let { (it * all * Minute).toLong() } }
        )
        controls = false
        clearSelection()
    }

    fun saveAudio() {
        viewModelScope.launch {
            tools.saver.save(now.value.book?.copies.orEmpty().filter { it.isAudio && it.saved == null }.take(1))
        }
    }

    // ---- The rest

    /** Nothing is asked twice: a finger that goes on moving starts from where it was. */
    private fun brighten(said: FromPage.Brightness) {
        val from = brightness ?: habits.value.brightness.takeIf { it >= 0 } ?: Half
        val level = (from + said.delta).coerceIn(Darkest, 1.0)
        brightness = level
        if (said.phase == "end") {
            viewModelScope.launch {
                tools.settings.set(PageChoices.Brightness, level)
                habits.first { it.brightness == level }
                brightness = null
            }
        }
    }

    private fun finish() {
        viewModelScope.launch {
            if (now.value.book?.finished == false) tools.opinions.finish(listOf(work))
            ended = true
        }
    }

    private fun stayAwake() {
        awake = true
        watch?.cancel()
        watch = viewModelScope.launch {
            delay(LongestPage)
            awake = false
        }
    }

    override fun onCleared() {
        book.isBeingRead = false
        tools.desk.putBack(work)
    }

    private companion object {
        const val LongestPhrase = 5
        const val Minute = 60_000
        const val LongestPage = 10 * 60_000L
        const val Half = 0.5
        const val Darkest = 0.01
    }
}

/** What a tap on the page does, by where it is. */
enum class Part { Back, Menu, Next }

private const val Side = 0.3

/** [x] is from 0 on the left to 1. In a book that is read from right to left the next page is on the left. */
fun partOf(x: Double, zones: Zones, rightToLeft: Boolean): Part {
    val left = x < Side
    val right = x > 1 - Side
    return when {
        !left && !right -> Part.Menu
        zones == Zones.NextOnBothSides -> Part.Next
        left == (zones == Zones.RightToLeft || rightToLeft) -> Part.Next
        else -> Part.Back
    }
}

/** A book may offer an address of the web or of a person, and nothing that would start an app or a script. */
internal fun leadsOut(address: String): Boolean =
    address.substringBefore(':', "").lowercase() in setOf("https", "http", "mailto")
