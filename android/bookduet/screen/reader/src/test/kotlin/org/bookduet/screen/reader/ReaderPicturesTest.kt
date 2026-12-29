package org.bookduet.screen.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.bookduet.library.PageColours
import org.bookduet.library.Playing
import org.bookduet.library.SaidWord
import org.bookduet.library.Settings
import org.bookduet.library.ShelfBook
import org.bookduet.library.Voice
import org.bookduet.library.WhySilent
import org.bookduet.library.sync.Checked
import org.bookduet.nav.ContentsPart
import org.bookduet.nav.Go
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Chapter
import org.bookduet.screen.reader.book.Finding
import org.bookduet.screen.reader.book.Length
import org.bookduet.screen.reader.book.Spot
import org.bookduet.screen.reader.book.TwoPages
import org.bookduet.file.Why
import org.bookduet.screen.reader.look.BottomLine
import org.bookduet.screen.reader.look.Fonts
import org.bookduet.screen.reader.look.FontsScreen
import org.bookduet.screen.reader.look.Margins
import org.bookduet.screen.reader.look.PageFont
import org.bookduet.screen.reader.look.PageLook
import org.bookduet.screen.reader.look.PageSettings
import org.bookduet.screen.reader.look.PageSettingsModel
import org.bookduet.screen.reader.look.PageSettingsScreen
import org.bookduet.screen.reader.look.Papers
import org.bookduet.screen.reader.look.TapZonesScreen
import org.bookduet.screen.reader.look.VolumeKeys
import org.bookduet.screen.reader.look.Zones
import org.bookduet.screen.reader.words.DictionariesDo
import org.bookduet.screen.reader.words.DictionariesNow
import org.bookduet.screen.reader.words.DictionariesScreen
import org.bookduet.screen.reader.words.Dictionary
import org.bookduet.screen.reader.words.Offered
import org.bookduet.store.Copy
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Setting
import org.bookduet.store.SettingRows
import org.bookduet.store.Work
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderPicturesTest {

    private val today = ZonedDateTime.of(2026, 12, 24, 21, 5, 0, 0, ZoneId.of("Europe/London"))

    private val book = ShelfBook(
        Work(1, "Белая гвардия", "Михаил Булгаков", addedAt = 0, pages = 312),
        listOf(Copy(1, 1, "phone", "a", "fb2", saved = "/a"), Copy(2, 1, "home", "b", "m4b")),
        reading = null
    )

    private val now = BookNow(
        book,
        stage = BookNow.Stage.Open,
        chapters = listOf(
            Chapter(0, "Часть первая", "", 0, 0.0),
            Chapter(1, "Глава 1", "", 1, 0.0),
            Chapter(2, "Глава 2", "", 1, 0.3),
            Chapter(3, "Часть вторая", "", 0, 0.6),
            Chapter(4, "Глава 3, в которой всё становится ещё длиннее, чем было", "", 1, 0.6)
        ),
        spot = Spot("", 0.32, 0.33),
        length = Length(560_000, 312)
    )

    private val highlight = Mark(
        "1", 1, MarkKind.Highlight, at = "", fraction = 0.3, text = "звезда пастушеская — вечерняя Венера",
        note = "Ask grandfather about this.", colour = 1, chapter = "Глава 1", page = 5, madeAt = 0
    )
    private val bookmark = Mark(
        "2",
        1,
        MarkKind.Bookmark,
        at = "",
        fraction = 0.4,
        chapter = "Глава 2",
        page = 38,
        madeAt = 0
    )

    private val act = ContentsDo({}, {}, {}, {}, {}, {})

    private object NoRows : SettingRows {
        override fun all(): Flow<List<Setting>> = flowOf(emptyList())

        override suspend fun put(setting: Setting) = Unit

        override suspend fun delete(name: String) = Unit
    }

    private val model by lazy {
        PageSettingsModel(
            Settings(NoRows),
            Fonts(ApplicationProvider.getApplicationContext())
        )
    }

    private val look = PageLook(
        Papers(PageColours.LikeApp, PageColours.LikeApp),
        PageFont.Literata,
        size = 18,
        spacing = 1.5,
        Margins.Medium,
        scroll = false,
        justify = true,
        hyphens = true,
        brightnessByEdge = true
    )

    /** As over the page, without the page. */
    @Composable
    private fun Sheet(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, content = content)
    }

    @Test
    fun contents() = checkPictures("contents") { ContentsScreen(now, emptyList(), ContentsPart.Chapters, 1100.0, act) }

    @Test
    fun notes() = checkPictures("notes") {
        ContentsScreen(now, listOf(highlight, bookmark), ContentsPart.Notes, 1100.0, act)
    }

    @Test
    fun nothingNoted() = checkPictures("nothing_noted") {
        ContentsScreen(now, emptyList(), ContentsPart.Notes, 1100.0, act)
    }

    @Test
    fun search() = checkPictures("search") {
        val hits = listOf(
            Finding.Hit("a", "…в небе стояли две звезды: ", "звезда", " пастушеская…", 0.1),
            Finding.Hit("b", "Одна ", "звезда", " висела над самым садом.", 0.7)
        )
        SearchScreen(now, Finding("звезда", hits, total = 2), {}, {}, {})
    }

    @Test
    fun menu() = checkPictures("menu") { Sheet { ReaderMenuSheet(now, 1, checked = 2, null, {}, {}) } }

    @Test
    fun `menu of a comic`() = checkPictures("menu_silent") {
        val comic = now.copy(book = book.copy(copies = listOf(Copy(1, 1, "phone", "a", "cbz"))))
        Sheet { ReaderMenuSheet(comic, 1, checked = 2, WhySilent.Pictures, {}, {}) }
    }

    @Test
    fun look() = checkPictures("look") {
        Sheet { PageLookSheet(look, PageFont.Shipped, TwoPages(null, null, all = true), model, {}, 1) }
    }

    @Test
    fun twoPages() = checkPictures("two_pages") { Sheet { TwoPagesSheet(TwoPages(null, true, true)) { _, _ -> } } }

    @Test
    fun twoDevices() = checkPictures("two_devices") {
        val seen = today.minusDays(1).withHour(22).withMinute(10).toInstant().toEpochMilli()
        Sheet {
            TwoDevices(
                Place(1, "t", PlaceKind.Text, 0.1, "", deviceName = "tablet", seenAt = seen),
                41,
                5,
                today,
                {},
                {},
                {}
            )
        }
    }

    @Test
    fun twoDevicesHeard() = checkPictures("two_devices_heard") {
        val seen = today.minusMinutes(50).toInstant().toEpochMilli()
        val heard = Place(1, "t", PlaceKind.Audio, 0.1, "7080000", deviceName = "Tablet", seenAt = seen, copy = 2)
        Sheet { TwoDevices(heard, 41, 5, today, {}, {}, {}) }
    }

    private val wrong = SaidWrong.Asked("пастушеская", "", Voice.Server("home", "anna"))

    private object NoWords : SaidWrongTaps {
        override fun hear(said: String) = Unit
        override fun keep(said: String, inAll: Boolean) = Unit
        override fun ask() = Unit
    }

    @Test
    fun saidWrong() = checkPictures("said_wrong") {
        val known = SaidWord("пастушеская", listOf("па\u0301стушеская", "пасту\u0301шеская", "пастуше\u0301ская"))
        Sheet { SaidWrongSheet(wrong.copy(known = known), NoWords) }
    }

    @Test
    fun `said wrong, while the server thinks`() = checkPictures("said_wrong_asking") {
        Sheet { SaidWrongSheet(wrong.copy(doing = SaidWrong.Doing.Asking), NoWords) }
    }

    @Test
    fun `said wrong, and the server is away`() = checkPictures("said_wrong_away") {
        Sheet { SaidWrongSheet(wrong.copy(problem = SaidWrong.Problem.NoAnswer), NoWords) }
    }

    private fun at(kind: PlaceKind, fraction: Double, at: String, hoursAgo: Long) =
        Place(1, "tablet", kind, fraction, at, seenAt = today.minusHours(hoursAgo).toInstant().toEpochMilli())

    private val mine = at(PlaceKind.Text, 0.01, "a", 0).copy(device = Place.ThisDevice)

    @Test
    fun devices() = checkPictures("devices") {
        val tablet = "Lenovo tablet of the whole family"
        val others = listOf(
            at(PlaceKind.Text, 0.13, "b", 23).copy(deviceName = tablet),
            at(PlaceKind.Audio, 0.15, "7080000", 26).copy(deviceName = tablet),
            at(PlaceKind.Text, 0.09, "", 80).copy(device = "web", deviceName = "Web reader"),
            at(PlaceKind.Text, 0.05, "", 700).copy(device = "bookorbit")
        )
        val now = DevicesNow(now, mine, null, others, mine.seenAt, today, reading = true)
        DevicesScreen(now, Checked.Answered, DevicesDo({}, {}, {}))
    }

    @Test
    fun devicesWithNoAnswer() = checkPictures("devices_no_answer") {
        val now = DevicesNow(now, mine, null, emptyList(), today.minusHours(3).toInstant().toEpochMilli(), today)
        DevicesScreen(now, Checked.NoAnswer, DevicesDo({}, {}, {}))
    }

    @Test
    fun backTo() = checkPictures("back_to") { Box(Modifier.fillMaxSize(), Alignment.Center) { BackTo(38, {}) } }

    @Test
    fun note() = checkPictures("note") {
        Sheet { NoteSheet(Writing(mark = highlight, colour = 1), { _, _ -> }, {}) }
    }

    @Test
    fun cantOpen() = checkPictures("cant_open") { FailedToOpen(Why.Damaged, now, Nowhere) {} }

    private object Nowhere : Go {
        override val below = null
        override fun to(place: To) = Unit

        override fun instead(place: To) = Unit

        override fun back() = Unit
    }

    private val sound = Playing(
        1, "Белая гвардия", "Михаил Булгаков", null, false, "Глава 1", 0, listOf(Playing.Chapter("Глава 1", 0)),
        atMillis = 6 * 60_000, ofMillis = 18 * 60_000 + 5_000, speed = 1f, sleep = null
    )

    private object NoTaps : PanelTaps {
        override fun speed() = Unit
        override fun skip(seconds: Int) = Unit
        override fun playOrPause() = Unit
        override fun sleepTimer() = Unit
        override fun comeBack() = Unit
        override fun chooseVoice() = Unit
        override fun download() = Unit
        override fun downloads() = Unit
    }

    /** The panel as it is in turn: heard, turned away from, without a voice, and not yet there. */
    @Test
    fun playing() = checkPictures("playing") {
        val saved = PanelLook(sound, false, 15, 15, SoundFile.Saved)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                PlayingPanel(saved, NoTaps)
                PlayingPanel(saved.copy(isAway = true, file = SoundFile.OnServer(312_000_000)), NoTaps)
                val problem = "This phone has no voice for the language of the book"
                PlayingPanel(saved.copy(now = sound.copy(paused = true, problem = problem), file = null), NoTaps)
                PlayingPanel(PanelLook(null, false, 15, 30, null), NoTaps)
            }
        }
    }

    @Test
    fun pageSettings() = checkPictures("page_settings") {
        val now = PageSettings(
            look,
            PageFont.Shipped.first(),
            Zones.LeftMenuRight,
            VolumeKeys.Off,
            twoPages = true,
            BottomLine.TimeAndPercent,
            brightness = -1.0,
            languages = 2
        )
        PageSettingsScreen(now, model, {}, {}, {})
    }

    @Test
    fun fonts() = checkPictures("fonts") {
        val own = PageFont("own", "My font", PageFont.Kind.Own("a"))
        FontsScreen(PageFont.Shipped + own, own, { FontFamily.Serif }, {}, {}, {}, {})
    }

    @Test
    fun tapZones() = checkPictures("tap_zones") { TapZonesScreen(Zones.LeftMenuRight, {}, {}) }

    @Test
    fun dictionaries() = checkPictures("dictionaries") {
        val here = listOf(
            Dictionary("a", null, "ru", "ru", 38_000_000, ""),
            Dictionary("b", "Ожегов", null, null, 9_000_000, "")
        )
        val offered = Offered.All.take(4)
        val now = DictionariesNow(here, offered, mapOf(offered[1].id to 0.4), "en", online = false)
        DictionariesScreen(now, DictionariesDo({}, {}, {}, {}, {}), {})
    }
}
