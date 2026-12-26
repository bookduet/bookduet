package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.bookduet.library.Hearing
import org.bookduet.library.PageColours
import org.bookduet.library.Settings
import org.bookduet.library.Undo
import org.bookduet.library.Voice
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Desk
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.book.TwoPages
import org.bookduet.screen.reader.book.isCfi
import org.bookduet.screen.reader.look.Fonts
import org.bookduet.screen.reader.look.FontsScreen
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.screen.reader.look.PageFont
import org.bookduet.screen.reader.look.PageSettings
import org.bookduet.screen.reader.look.PageSettingsModel
import org.bookduet.screen.reader.look.PageSettingsScreen
import org.bookduet.screen.reader.look.PhoneBrightness
import org.bookduet.screen.reader.look.TapZonesScreen
import org.bookduet.screen.reader.look.paper
import org.bookduet.screen.reader.words.Dictionaries
import org.bookduet.screen.reader.words.DictionariesDo
import org.bookduet.screen.reader.words.DictionariesNow
import org.bookduet.screen.reader.words.DictionariesScreen
import org.bookduet.screen.reader.words.Offered
import org.bookduet.screen.reader.words.WordChoices
import org.bookduet.store.Mark
import org.bookduet.store.PlaceKind
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.Messages
import org.bookduet.ui.R as UiR

/** Keeps the open book open for as long as a screen about it is on the trail. */
internal class BookHold(private val desk: Desk, private val work: Long) : ViewModel() {
    val book: OpenBook = desk.take(work)

    /** Goes on when the sheet it was asked from has closed. */
    fun run(what: suspend CoroutineScope.() -> Unit) = viewModelScope.launch(block = what)

    override fun onCleared() = desk.putBack(work)
}

/** The open book and the screens that belong to its page, those among the settings too. */
@Suppress("TooManyFunctions") // One for each screen.
@ContributesIntoSet(AppScope::class)
@Inject
class ReaderScreens(
    private val tools: ReaderTools,
    private val desk: Desk,
    private val settings: Settings,
    private val fonts: Fonts,
    private val dictionaries: Dictionaries,
    private val scope: CoroutineScope
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        // By its book alone, so that the page stays when it is asked for something else.
        entry<To.Read>({ "read ${it.work}" }) { Read(it, go) }
        entry<To.Contents> { Contents(it, go) }
        entry<To.SearchInBook> { Search(it.work, go) }
        entry<To.Devices> { Devices(it.work, go) }
        entry<To.ReaderMenu> { Menu(it.work, go) }
        entry<To.PageLook> { Look(it.work, go) }
        entry<To.TwoPages> { place ->
            val hold = hold(place.work)
            val two by hold.book.twoPages.state.collectAsStateWithLifecycle(null)
            two?.let { TwoPagesSheet(it) { on, scope -> hold.run { hold.book.twoPages.choose(on, scope) } } }
        }
        entry<To.PageSettings> { PageSettings(go) }
        entry<To.Fonts> { FontList(go) }
        entry<To.TapZones> {
            val model = lookModel()
            val zones by model.of(PageChoices.Zone).collectAsStateWithLifecycle(PageChoices.Zone.atFirst)
            TapZonesScreen(zones, { model.set(PageChoices.Zone, it) }, go::back)
        }
        entry<To.Dictionaries> { DictionaryList(go) }
    }

    @Composable
    private fun hold(work: Long): BookHold = viewModel { BookHold(desk, work) }

    @Composable
    private fun lookModel(): PageSettingsModel = viewModel { PageSettingsModel(settings, fonts) }

    @Composable
    private fun Read(place: To.Read, go: Go) {
        // What was asked for counts once: when Android brings the app back, the book opens where the reader was.
        val wish = place.toString()
        var asked by rememberSaveable { mutableStateOf<String?>(null) }
        val model = viewModel { ReaderModel(place, isAnew = asked != wish, tools) }
        LaunchedEffect(wish) {
            if (asked != null && asked != wish) model.asked(place)
            asked = wish
        }
        ReaderScreen(model, place.work, go)
    }

    @Composable
    private fun Contents(place: To.Contents, go: Go) {
        val hold = hold(place.work)
        val book = hold.book
        val now by book.state.collectAsStateWithLifecycle()
        val marks by book.marks.all.collectAsStateWithLifecycle()
        val speed by settings.of(PageChoices.Speed).collectAsStateWithLifecycle(PageChoices.Speed.atFirst)
        var part by rememberSaveable { mutableStateOf(place.part) }
        val leap = leap(book, go)
        val messages = LocalMessages.current
        val removed = stringResource(R.string.removed)
        val undo = stringResource(UiR.string.undo)
        Behind(book, now) {
            ContentsScreen(
                now,
                marks,
                part,
                speed,
                ContentsDo(
                    open = { part = it },
                    chapter = { leap(OpenBook.To.Part(it)) },
                    mark = { mark -> if (mark.inAudio) hear(mark, book, now, go) else leap(placeOf(mark, now)) },
                    remove = { mark -> hold.run { messages.undoable(removed, undo, book.marks.delete(mark)) } },
                    share = { go.to(To.ShareNotes(place.work)) },
                    back = go::back
                )
            )
        }
    }

    /** A mark made while listening is a moment of the sound. The page goes with it when there is one. */
    private fun hear(mark: Mark, book: OpenBook, now: BookNow, go: Go) {
        val at = mark.at.toLongOrNull()
        when {
            now.book?.hasText != true -> go.to(To.Player(mark.work, mark.copy, at))
            book.isBeingRead -> {
                tools.listening.play(mark.work, mark.copy?.let(Voice::Narrator), at)
                book.voice.start()
                go.back()
            }
            else -> go.instead(To.Read(mark.work, mark.at, mark.copy, listen = true))
        }
    }

    @Composable
    private fun Search(work: Long, go: Go) {
        val book = hold(work).book
        val now by book.state.collectAsStateWithLifecycle()
        val found by book.search.found.collectAsStateWithLifecycle()
        val leap = leap(book, go)
        Behind(book, now) {
            SearchScreen(now, found, book.search::find, { leap(OpenBook.To.Found(it.cfi)) }, go::back)
        }
    }

    @Composable
    private fun Devices(work: Long, go: Go) {
        val model = viewModel { DevicesModel(work, desk, tools.syncing, tools.shelf, tools.places, tools.clock) }
        val now by model.now.collectAsStateWithLifecycle()
        val messages = LocalMessages.current
        val moved = stringResource(R.string.moved)
        val back = stringResource(R.string.back_to_last_place)
        val shown = now ?: return
        DevicesScreen(
            shown,
            model.checked,
            DevicesDo(
                check = model::check,
                go = { place ->
                    if (place == null) model.stay()
                    when {
                        place == null && shown.reading -> go.back()
                        place == null -> go.instead(if (shown.isHeard) To.Player(work) else To.Read(work))
                        place.kind == PlaceKind.Text && shown.hasText || !shown.hasAudio ->
                            model.goTo(place) { showPage(work, go) }
                        else -> {
                            val before = shown.heardAt
                            val at = shown.timeOf(place)
                            go.instead(To.Player(work, at?.first, at?.second))
                            if (before != null) {
                                messages.offer(moved, back) { tools.listening.play(work, atMillis = before) }
                            }
                        }
                    }
                },
                back = go::back
            )
        )
    }

    @Composable
    private fun Menu(work: Long, go: Go) {
        val hold = hold(work)
        val book = hold.book
        val now by book.state.collectAsStateWithLifecycle()
        val checked by book.places.checkedAt.collectAsStateWithLifecycle(null)
        val hearing by book.hearing.collectAsStateWithLifecycle()
        val messages = LocalMessages.current
        val undo = stringResource(UiR.string.undo)
        val said = stringResource(if (now.spot?.bookmarks?.isNotEmpty() == true) R.string.unmarked else R.string.marked)
        val since = checked?.let { (book.places.today().toInstant().toEpochMilli() - it) / Minute }
        ReaderMenuSheet(now, work, since, (hearing as? Hearing.No)?.why, {
            hold.run {
                messages.undoable(said, undo, book.marks.toggleBookmark())
                go.back()
            }
        }, go::to)
    }

    @Composable
    private fun Look(work: Long, go: Go) {
        val book = hold(work).book
        val model = lookModel()
        val look by model.look.collectAsStateWithLifecycle(null)
        val two by book.twoPages.state.collectAsStateWithLifecycle(TwoPages(null, null, all = true))
        val own by fonts.added.collectAsStateWithLifecycle()
        look?.let { PageLookSheet(it, PageFont.Shipped.sortedBy(::inSheet) + own, two, model, go::to, work) }
    }

    /** The drawing has the phone's own beside the first. */
    private fun inSheet(font: PageFont) = if (font.kind ==
        PageFont.Kind.Phone
    ) 1 else PageFont.Shipped.indexOf(font) * 2

    @Composable
    private fun PageSettings(go: Go) {
        val model = lookModel()
        val look by model.look.collectAsStateWithLifecycle(null)
        val zones by model.of(PageChoices.Zone).collectAsStateWithLifecycle(PageChoices.Zone.atFirst)
        val volume by model.of(PageChoices.Volume).collectAsStateWithLifecycle(PageChoices.Volume.atFirst)
        val two by model.of(PageChoices.TwoPages).collectAsStateWithLifecycle(PageChoices.TwoPages.atFirst)
        val bottom by model.of(PageChoices.Bottom).collectAsStateWithLifecycle(PageChoices.Bottom.atFirst)
        val brightness by model.of(PageChoices.Brightness).collectAsStateWithLifecycle(PhoneBrightness)
        val here by dictionaries.onPhone.collectAsStateWithLifecycle()
        val languages = here.flatMap { listOfNotNull(it.from, it.to) }.distinct().size
        val add = addFont(model)
        look?.let {
            val now = PageSettings(it, fonts.find(it.font), zones, volume, two, bottom, brightness, languages)
            PageSettingsScreen(now, model, add, go::to, go::back)
        }
    }

    @Composable
    private fun FontList(go: Go) {
        val model = lookModel()
        val chosen by model.of(PageChoices.Font).collectAsStateWithLifecycle(PageChoices.Font.atFirst)
        val own by fonts.added.collectAsStateWithLifecycle()
        FontsScreen(
            PageFont.Shipped + own,
            fonts.find(chosen),
            fonts::family,
            { model.set(PageChoices.Font, it.id) },
            model::remove,
            addFont(model),
            go::back
        )
    }

    @Composable
    private fun addFont(model: PageSettingsModel): () -> Unit {
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val scope = rememberCoroutineScope()
        val notOne = stringResource(R.string.not_a_font)
        return {
            scope.launch {
                val picked =
                    outside.file("font/*", "application/x-font-ttf", "application/octet-stream") ?: return@launch
                if (!model.add(picked)) messages.say(notOne)
            }
        }
    }

    @Composable
    private fun DictionaryList(go: Go) {
        val here by dictionaries.onPhone.collectAsStateWithLifecycle()
        val fetching by dictionaries.fetching.collectAsStateWithLifecycle()
        val to by settings.of(WordChoices.TranslateTo).collectAsStateWithLifecycle(WordChoices.TranslateTo.atFirst)
        val online by settings.of(WordChoices.Online).collectAsStateWithLifecycle(false)
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val scope = rememberCoroutineScope()
        val (didNotCome, notOne, removed) =
            listOf(R.string.did_not_come, R.string.not_a_dictionary, R.string.removed).map { stringResource(it) }
        val undo = stringResource(UiR.string.undo)
        DictionariesScreen(
            DictionariesNow(here, Offered.All.filter { one -> here.none { it.id == one.id } }, fetching, to, online),
            DictionariesDo(
                // Goes on when the reader leaves: a large one takes a while.
                get = { wanted ->
                    this@ReaderScreens.scope.launch {
                        if (!dictionaries.get(
                                wanted
                            )
                        ) messages.say(didNotCome)
                    }
                },
                remove = { scope.launch { messages.undoable(removed, undo, dictionaries.remove(it)) } },
                add = {
                    scope.launch {
                        val picked = outside.file("application/zip", "application/octet-stream") ?: return@launch
                        if (!dictionaries.add(picked)) messages.say(notOne)
                    }
                },
                translateTo = { scope.launch { settings.set(WordChoices.TranslateTo, it) } },
                online = { scope.launch { settings.set(WordChoices.Online, it) } }
            ),
            go::back
        )
    }

    private companion object {
        const val Minute = 60_000
    }
}

private fun Messages.undoable(text: String, undo: String, back: Undo) = undoable(text, undo) { back.undo() }

/** In another copy than the one it was made in, a mark has only its distance from the start. */
private fun placeOf(mark: Mark, now: BookNow): OpenBook.To = if (isCfi(mark.at) &&
    (mark.copy == null || mark.copy == now.copy?.id)
) OpenBook.To.Cfi(mark.at) else OpenBook.To.Fraction(mark.fraction)

/** Goes to a place in the book and to the page. From the player, the voice goes there too. */
private fun leap(book: OpenBook, go: Go): (OpenBook.To) -> Unit = { to ->
    book.leap(to)
    showPage(book.work, go, listen = go.below is To.Player)
}

/** The player may lie between the page and a screen about its book. */
private fun showPage(work: Long, go: Go, listen: Boolean = false) =
    if (go.below is To.Read) go.back() else go.instead(To.Read(work, listen = listen))

/**
 * When Android brings the app back to one of these screens, the book isn't open yet, and the page only opens where it
 * has room: it gets it behind [screen], unseen.
 */
@Composable
private fun Behind(book: OpenBook, now: BookNow, screen: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (now.stage == BookNow.Stage.Opening) {
            BookPage(book, PageColours.LikeApp.paper(), Modifier.fillMaxSize().alpha(0f))
        }
        Surface(Modifier.fillMaxSize(), content = screen)
    }
}
