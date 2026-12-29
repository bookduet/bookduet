package org.bookduet.screen.listen

import java.time.LocalDate
import org.bookduet.library.FreeBook
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.Playing
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Voice
import org.bookduet.library.VoicesFor
import org.bookduet.library.WhySilent
import org.bookduet.server.Offer
import org.bookduet.server.Rights
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListenPicturesTest {
    private val anna = ReadingVoice.OnServer("home", "anna", "Анна", "Calm", hasSample = true)
    private val dmitry = ReadingVoice.OnServer("home", "dmitry", "Дмитрий", "Deep", hasSample = true)
    private val now = Playing(
        1, "Жизнь Пи", "Янн Мартел", null, false, "Глава 31", 1,
        listOf(Playing.Chapter("Глава 30", 0), Playing.Chapter("Глава 31", 600_000)), 1_445_000, 2_617_000, 1f, null
    )

    private object NoTaps : PlayerTaps, ListeningTaps, AiVoiceTaps, NarratorsTaps {
        override fun back() = Unit
        override fun menu() = Unit
        override fun speed() = Unit
        override fun skip(seconds: Int) = Unit
        override fun playOrPause() = Unit
        override fun sleepTimer() = Unit
        override fun seek(atMillis: Long) = Unit
        override fun chapters() = Unit
        override fun bookmark() = Unit
        override fun text() = Unit
        override fun chooseVoice() = Unit
        override fun skipBack(seconds: Int) = Unit
        override fun skipForward(seconds: Int) = Unit
        override fun sleep() = Unit
        override fun stepBack(on: Boolean) = Unit
        override fun reader(reader: Reader) = Unit
        override fun addServer() = Unit
        override fun hear(reader: Reader) = Unit
        override fun voices() = Unit
        override fun voice(voice: ReadingVoice.OnServer) = Unit
        override fun hear(voice: ReadingVoice.OnServer) = Unit
        override fun chapter(chapter: Narrated.Chapter) = Unit
        override fun save(chapters: List<Int>) = Unit
        override fun stop(chapter: Int) = Unit
        override fun removeAll() = Unit
        override fun make() = Unit
        override fun stopMaking() = Unit
        override fun listen() = Unit
        override fun choose(voice: Voice) = Unit
        override fun aiVoice() = Unit
        override fun how(why: NarratorsLook.Why) = Unit
        override fun get(reading: FreeBook) = Unit
        override fun shop(offer: Offer) = Unit
        override fun country() = Unit
    }

    @Test
    fun player() = checkPictures("player") {
        PlayerScreen(now, PlayerLook(15, 15, hasText = true, sleep = "Stops in 15 min"), NoTaps)
    }

    @Test
    fun `player with a problem`() = checkPictures("player_problem") {
        PlayerScreen(
            now.copy(paused = true, problem = "Your server can't be reached. Check the connection, then tap play."),
            PlayerLook(15, 15, hasText = false, sleep = null),
            NoTaps
        )
    }

    @Test
    fun mini() = checkPictures("mini") { MiniPlayer(now, {}, {}) }

    @Test
    fun speed() = checkPictures("speed") { SpeedSheet(1.0, {}, false, {}) }

    @Test
    fun sleep() = checkPictures("sleep") { SleepSheet(12, true, {}, true, {}) }

    @Test
    fun `usual sleep`() = checkPictures("usual_sleep") { UsualSleepSheet(45, {}, true, {}) }

    @Test
    fun listening() = checkPictures("listening") {
        ListeningScreen(
            ListeningLook(
                server = true,
                languages = listOf("Русский", "English"),
                samples = setOf(Reader.Server, Reader.Phone)
            ),
            NoTaps
        )
    }

    @Test
    fun voices() = checkPictures("voices") {
        val phone = ReadingVoice.OnPhone("ru-1", offline = true)
        VoicesScreen(
            listOf("ru", "en"),
            "ru",
            {},
            VoicesFor(listOf(anna, dmitry), listOf(phone), anna, true),
            {},
            {},
            {},
            {}
        )
    }

    @Test
    fun `online voices`() = checkPictures("voices_online") {
        val phone = listOf(
            ReadingVoice.OnPhone("en-1", offline = true),
            ReadingVoice.OnPhone("en-2", offline = false, allowed = false),
            ReadingVoice.OnPhone("en-3", offline = false)
        )
        VoicesScreen(
            listOf("ru", "en"),
            "en",
            {},
            VoicesFor(emptyList(), phone, phone[0], true),
            {},
            {},
            {},
            {}
        )
    }

    private fun offer(name: String, price: String? = null, rights: Rights = Rights.TheirAppOnly) =
        Offer(name, name, "https://example.org/", price, rights)

    private val annaReads = NarratorsLook.AiVoice.Ready(Voice.Server("home", "anna"), "Анна")
    private val arthurReads = NarratorsLook.AiVoice.Ready(Voice.Server("home", "arthur"), "Arthur")
    private val shops =
        listOf(offer("Libro.fm", rights = Rights.Kept), offer("Apple Books", "£12.99"), offer("Audible"), offer("Kobo"))
    private val hyperion =
        NarratorsLook(
            "Hyperion",
            "en",
            "GB",
            shops = shops,
            ai = arthurReads,
            fromPhone = true,
            chosen = arthurReads.voice
        )

    private fun reading(minutes: Int) = FreeBook(
        Connected("librivox", "librivox", "LibriVox", addedAt = 1),
        FoundBook("$minutes", "Dracula", "Bram Stoker", listOf(FoundFile("mp3")), minutes = minutes)
    )

    private fun narrators(name: String, look: NarratorsLook) = checkPictures(name) { NarratorsScreen(look, NoTaps) }

    @Test
    fun narrators() = narrators(
        "narrators",
        NarratorsLook(
            "Белая гвардия",
            "ru",
            "GB",
            yours = listOf(
                NarratorsLook.Yours(
                    Voice.Narrator(1),
                    "Первый чтец",
                    760,
                    NarratorsLook.Place.Server,
                    NarrationScore(4.6, 2_000)
                )
            ),
            inShops = listOf(NarratorsLook.InShop("Второй чтец", 665, offer("Litres"), NarrationScore(3.1, 90))),
            ai = annaReads,
            fromPhone = true,
            chosen = Voice.Narrator(1)
        )
    )

    @Test
    fun `narrators to buy`() = narrators("narrators_shops", hyperion)

    @Test
    fun `narrators for free`() = narrators(
        "narrators_free",
        hyperion.copy(title = "Dracula", free = listOf(928, 1025, 700, 800).map(::reading))
    )

    @Test
    fun `many rated narrators, and a server that is away`() = narrators(
        "narrators_rated",
        hyperion.copy(
            inShops = (1..5).map {
                NarratorsLook.InShop("Reader $it", 1200 + it, offer("Audible"), NarrationScore(4.5, 900))
            },
            pricesFrom = 1_798_000_000_000,
            today = LocalDate.of(2026, 12, 29),
            ai = NarratorsLook.AiVoice.No(NarratorsLook.Why.Away, saved = 3),
            chosen = Voice.Phone
        )
    )

    @Test
    fun `narrators without a server`() = narrators(
        "narrators_alone",
        hyperion.copy(
            shops = listOf(offer("Audible")),
            ai = NarratorsLook.AiVoice.No(NarratorsLook.Why.NoServer),
            chosen = Voice.Phone
        )
    )

    @Test
    fun `narrators when no voice knows the language`() = narrators(
        "narrators_voiceless",
        hyperion.copy(
            shops = emptyList(),
            ai = NarratorsLook.AiVoice.No(NarratorsLook.Why.NoVoice),
            fromPhone = false,
            silent = WhySilent.NoVoice,
            chosen = null
        )
    )

    @Test
    fun `narrators of a comic`() = narrators(
        "narrators_silent",
        NarratorsLook(
            "Бэтмен",
            "ru",
            "GB",
            shops = listOf(offer("Litres", rights = Rights.Kept)),
            silent = WhySilent.Pictures
        )
    )

    @Test
    fun `narrators with an online voice`() = narrators(
        "narrators_online",
        NarratorsLook(
            "Черный маг",
            "ru",
            "GB",
            ai = annaReads,
            fromPhone = true,
            chosen = Voice.Phone,
            phoneVoice = ReadingVoice.OnPhone("ru-net", offline = false)
        )
    )

    @Test
    fun `ai voice of a server that is away`() = checkPictures("ai_voice_away") {
        val chapters = listOf(State.Saved, State.OnServer()).mapIndexed { index, state ->
            // What comes before the first heading has no name.
            Narrated.Chapter(index, "Глава $index".takeIf { index > 0 }, 31, index * 1_860_000L, state)
        }
        val narrated = Narrated("home", listOf(anna, dmitry), "anna", chapters, Narrated.Server.Away, hasSaved = true)
        AiVoiceScreen(AiVoiceLook("Белая гвардия", narrated), NoTaps)
    }

    private fun narrated(ahead: Narrated.Ahead, vararg states: State) = Narrated(
        "home",
        listOf(anna, dmitry),
        "anna",
        states.mapIndexed { index, state ->
            Narrated.Chapter(index + 1, "Глава ${index + 1}", 31, index * 1_860_000L, state)
        },
        ahead = ahead,
        hasSaved = State.Saved in states
    )

    private fun aiVoice(name: String, narrated: Narrated) =
        checkPictures(name) { AiVoiceScreen(AiVoiceLook("Белая гвардия", narrated), NoTaps) }

    @Test
    fun `ai voice`() = aiVoice(
        "ai_voice",
        narrated(Narrated.Ahead.No, State.Saved, State.Coming(0.4), State.OnServer(), State.Waiting, State.Failed)
    )

    @Test
    fun `ai voice that reads the whole book ahead`() = aiVoice(
        "ai_voice_making",
        narrated(Narrated.Ahead.Making, State.Saved, State.OnServer(1.0), State.OnServer(0.4), State.OnServer())
    )

    @Test
    fun `ai voice that is still at a chapter the phone has asked for`() = aiVoice(
        "ai_voice_both",
        narrated(Narrated.Ahead.Making, State.Saved, State.Coming(0.4), State.OnServer())
    )

    @Test
    fun `ai voice that is a chapter ahead of what comes to the phone`() = aiVoice(
        "ai_voice_ahead",
        narrated(Narrated.Ahead.Making, State.Coming(0.7), State.OnServer(0.4), State.OnServer())
    )

    @Test
    fun `ai voice that waits for the night`() =
        aiVoice("ai_voice_night", narrated(Narrated.Ahead.AtNight, State.OnServer(1.0), State.OnServer(0.4)))

    @Test
    fun `ai voice that has read all`() =
        aiVoice("ai_voice_ready", narrated(Narrated.Ahead.Ready, State.OnServer(1.0), State.OnServer(1.0)))

    @Test
    fun `make the whole book`() = checkPictures("make_book") {
        MakeBookSheet("Hyperion", narrated(Narrated.Ahead.No, State.OnServer()), wifiOnly = true) { _, _ -> }
    }
}
