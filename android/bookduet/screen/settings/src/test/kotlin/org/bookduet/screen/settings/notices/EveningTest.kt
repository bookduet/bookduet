package org.bookduet.screen.settings.notices

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.bookduet.library.Choice
import org.bookduet.library.Following
import org.bookduet.library.Goals
import org.bookduet.library.ReadingTime
import org.bookduet.library.RoomShelf
import org.bookduet.library.Settings
import org.bookduet.nav.BookRef
import org.bookduet.nav.To
import org.bookduet.screen.settings.MovedClock
import org.bookduet.screen.settings.ToldAdvice
import org.bookduet.screen.settings.launchable
import org.bookduet.screen.settings.newDatabase
import org.bookduet.server.KnownBook
import org.bookduet.store.BookList
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.bookduet.store.Listed
import org.bookduet.store.PlaceKind
import org.bookduet.store.Reading
import org.bookduet.store.Sitting
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class EveningTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val database = newDatabase()
    private val clock = MovedClock()
    private val advice = ToldAdvice()
    private val settings = Settings(database.settings())
    private val following = Following(database.tastes())
    private val finder =
        NewsFinder(database.news(), database.nexts(), advice, following, database.answers(), settings, clock)
    private val evening = Evening(
        app,
        finder,
        Notices(launchable(app)),
        settings,
        ReadingTime(database.stats(), settings, clock),
        RoomShelf(database.books(), database.readings())
    )

    @Before
    fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @After
    fun close() = database.close()

    private suspend fun want(vararg kinds: Choice<Boolean>) = kinds.forEach { settings.set(it, true) }

    private fun shown(): List<Notification> =
        shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications

    private fun said() = shown().single().extras.let {
        "${it.getCharSequence(Notification.EXTRA_TITLE)} / ${it.getCharSequence(Notification.EXTRA_BIG_TEXT)}"
    }

    private suspend fun has(title: String, format: String = "epub", series: String? = null): Long {
        database.books().add("s", listOf(FoundBook(title, title, "Ann", listOf(FoundFile(format)), series = series)), 1)
        return database.books().search(title).single().id
    }

    private fun known(title: String, year: Int? = 2026, author: String = "Ann") =
        KnownBook(title, title, author, year = year)

    @Test
    fun `nothing wanted, nothing said`() = runTest {
        evening.notice()
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `the reminder comes only on a day that does not count`() = runTest {
        want(Goals.Remind)
        val book = has("Emma")
        database.readings().put(Reading(book, 0.2, openedAt = 5))
        val yesterday = clock.millis() - 24 * 3_600_000
        database.sittings().put(Sitting("1", book, PlaceKind.Text, yesterday, yesterday + 600_000, 600_000))
        evening.notice()
        assertThat(said()).contains("Go on with Emma")
        shown().single().let { assertThat(it.channelId).isEqualTo("reminder") }
        app.getSystemService(NotificationManager::class.java).cancelAll()
        database.sittings().put(Sitting("2", book, PlaceKind.Audio, clock.millis() - 600_000, clock.millis(), 600_000))
        evening.notice()
        assertThat(shown()).isEmpty()
    }

    @Test
    fun `without Android's permission nothing is asked of the server`() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        want(NoticeChoices.NextInSeries)
        database.readings().put(Reading(has("One", series = "S"), 1.0))
        advice.series["S"] = listOf(known("One"))
        evening.notice()
        assertThat(database.news().series(5)).hasSize(1)
        assertThat(finderKnows("series S Ann")).isFalse()
    }

    private suspend fun finderKnows(topic: String): Boolean = database.answers().to("news $topic").first() != null

    @Test
    fun `a book new in a series is news once, and only when it is out and not here`() = runTest {
        want(NoticeChoices.NextInSeries)
        database.readings().put(Reading(has("One", series = "S"), 1.0))
        advice.series["S"] = listOf(known("One"), known("Two"), known("Later", year = 2027))
        assertThat(finder.find()).isEmpty()
        has("Mine (S Book Five)", series = "S")
        advice.series["S"] = advice.series.getValue("S") + known("Three") + known("Mine")
        assertThat(finder.find()).containsExactly(
            News(News.Kind.NextInSeries, "Three", "Ann", To.Series("S", "Ann"))
        )
        assertThat(finder.find()).isEmpty()
        clock.at = clock.at.plusSeconds(10L * 24 * 3_600)
        assertThat(finder.find().single().title).isEqualTo("Later")
    }

    @Test
    fun `an answer that is only the last one kept says nothing new`() = runTest {
        want(NoticeChoices.NewByAuthors)
        following.follow("Ann")
        advice.authors["Ann"] = listOf(known("One"))
        assertThat(finder.find()).isEmpty()
        advice.authors["Ann"] = listOf(known("One"), known("Two"))
        advice.reachable = false
        assertThat(finder.find()).isEmpty()
        advice.reachable = true
        assertThat(finder.find().single()).isEqualTo(News(News.Kind.NewByAuthor, "Two", "Ann", To.Author("Ann")))
        following.follow("Ann", follow = false)
        advice.authors["Ann"] = listOf(known("Three"))
        assertThat(finder.find()).isEmpty()
    }

    @Test
    fun `a book the reader wants gets an audiobook, in a shop or here`() = runTest {
        want(NoticeChoices.GetsAudio)
        val list = database.lists().make(BookList(0, "Wanted", true, 1))
        val (sold, here, always) = listOf("Sold", "Here", "Always").map { has(it) }
        has("Unwanted")
        database.lists().put(listOf(sold, here, always).map { Listed(0, list, work = it, addedAt = 1) })
        advice.sold += "Always"
        assertThat(finder.find()).isEmpty()
        advice.sold += listOf("Sold", "Unwanted")
        database.books().add("t", listOf(FoundBook("h", "Here", "Ann", listOf(FoundFile("m4b")))), 2)
        assertThat(finder.find()).containsExactly(
            News(News.Kind.NowAsAudio, "Here", "Ann", To.Book(BookRef.Yours(here))),
            News(News.Kind.NowAsAudio, "Sold", "Ann", To.Book(BookRef.Yours(sold)))
        )
        assertThat(finder.find()).isEmpty()
    }

    @Test
    fun `everything of one day is in one notification`() = runTest {
        want(NoticeChoices.NewByAuthors, Goals.Remind)
        following.follow("Ann")
        advice.authors["Ann"] = listOf(known("One"))
        finder.find()
        advice.authors["Ann"] = listOf(known("One"), known("Two"), known("Three"))
        evening.notice()
        assertThat(said()).isEqualTo(
            "2 new books for you / New from an author you follow: Two\nNew from an author you follow: Three\n" +
                "No reading yet today. There is still time for a page."
        )
    }

    @Test
    fun `the next round is today or tomorrow, also when the clocks change`() {
        val zone = ZoneId.of("Europe/London")
        val at = LocalTime.of(21, 0)
        fun next(now: String) = Rounds.nextAfter(ZonedDateTime.parse(now).withZoneSameInstant(zone), at).toString()
        assertThat(next("2026-12-24T20:59:00Z")).startsWith("2026-12-24T21:00Z")
        assertThat(next("2026-12-24T21:00:00Z")).startsWith("2026-12-25T21:00Z")
        assertThat(next("2026-03-28T21:30:00Z")).startsWith("2026-03-29T21:00+01:00")
    }
}
