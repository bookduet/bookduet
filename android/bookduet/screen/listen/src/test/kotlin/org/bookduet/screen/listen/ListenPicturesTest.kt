package org.bookduet.screen.listen

import org.bookduet.library.ListenChoices.Reader
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.Playing
import org.bookduet.library.ReadingVoice
import org.bookduet.library.Voice
import org.bookduet.library.VoicesFor
import org.bookduet.library.WhySilent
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

    private object NoTaps : PlayerTaps, ListeningTaps, AiVoiceTaps {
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
        override fun listen() = Unit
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

    @Test
    fun narrators() = checkPictures("narrators") {
        NarratorsScreen(
            NarratorsLook(
                "Белая гвардия",
                listOf(NarratorsLook.Yours(Voice.Narrator(1), "Первый чтец", 760, false, NarrationScore(4.6, 2_000))),
                listOf(NarratorsLook.InShop("Второй чтец", 665, "Litres", "", NarrationScore(3.1, 90))),
                fromServer = true,
                fromPhone = true,
                silent = null,
                chosen = Voice.Narrator(1)
            ),
            {},
            {},
            {},
            {}
        )
    }

    @Test
    fun `narrators of a comic`() = checkPictures("narrators_silent") {
        val shop = NarratorsLook.InShop("Второй чтец", 665, "Litres", "", NarrationScore(3.1, 90))
        NarratorsScreen(
            NarratorsLook("Бэтмен", emptyList(), listOf(shop), false, false, WhySilent.Pictures, null),
            {},
            {},
            {},
            {}
        )
    }

    @Test
    fun `narrators with an online voice`() = checkPictures("narrators_online") {
        val phone = ReadingVoice.OnPhone("ru-net", offline = false)
        NarratorsScreen(
            NarratorsLook("Черный маг", emptyList(), emptyList(), true, true, null, Voice.Phone, phone),
            {},
            {},
            {},
            {}
        )
    }

    @Test
    fun `ai voice`() = checkPictures("ai_voice") {
        val states = listOf(State.Saved, State.Coming(0.4), State.OnServer, State.Waiting, State.Failed)
        val chapters = states.mapIndexed { index, state ->
            Narrated.Chapter(index + 1, "Глава ${index + 1}", 31, index * 1_860_000L, state)
        }
        AiVoiceScreen(AiVoiceLook("Белая гвардия", Narrated("home", listOf(anna, dmitry), "anna", chapters)), NoTaps)
    }
}
