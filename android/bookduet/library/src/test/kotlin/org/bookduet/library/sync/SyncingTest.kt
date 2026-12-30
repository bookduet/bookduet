package org.bookduet.library.sync

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import org.bookduet.library.SourceChoices
import org.bookduet.sources.RemoteMark
import org.bookduet.sources.RemotePlace
import org.bookduet.sources.ServerClocks
import org.bookduet.sources.SourceProblem
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.bookduet.store.PlaceKind.Audio
import org.bookduet.store.PlaceKind.Text
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncingTest {
    private val time = TestTime()
    private val home = FakeServer()
    private val ours = FakeServer(eachDevice = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val phones = mutableListOf<TestPhone>()

    private fun phone(
        name: String = "Phone",
        servers: Map<String, FakeServer> = mapOf("home" to home),
        ours: FakeServer? = null
    ) = TestPhone(name, servers, time, ours, scope).also { phones += it }

    @After
    fun close() {
        scope.cancel()
        phones.forEach { it.database.close() }
    }

    // ---- Places

    @Test
    fun `a place goes to the server, and the server's echo of it is no other device`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.reads(war, 0.1)
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.Answered)
        assertThat(home.places.single().fraction).isEqualTo(0.1)
        phone.syncing.check(war)
        assertThat(phone.others(war)).isEmpty()
        assertThat(phone.syncing.checkedAt(war).first()).isEqualTo(phone.clock.millis())
    }

    @Test
    fun `nothing is sent twice, and only what moved is sent again`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.reads(war, 0.1)
        repeat(3) { phone.syncing.check(war) }
        assertThat(home.sent).hasSize(1)
        time.pass(1)
        phone.reads(war, 0.2)
        phone.syncing.all()
        phone.syncing.all()
        assertThat(home.sent).hasSize(2)
    }

    @Test
    fun `a place of another device is written down beside this phone's own, which stays`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.reads(here, 0.1)
        phone.syncing.check(here)
        time.pass(10)
        tablet.syncing.check(there)
        tablet.reads(there, 0.4)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(phone.mine(here, Text)!!.fraction).isEqualTo(0.1)
        val other = phone.others(here).single()
        assertThat(other.fraction).isEqualTo(0.4)
        assertThat(other.copy).isEqualTo(phone.mine(here, Text)!!.copy)
        // Its server keeps the last one, not the place of whoever only opened the book.
        assertThat(home.places.single().fraction).isEqualTo(0.4)
        // And when the reader goes on here, the tablet's place is still known.
        time.pass(1)
        phone.reads(here, 0.11)
        phone.syncing.check(here)
        phone.syncing.check(here)
        assertThat(home.places.single().fraction).isEqualTo(0.11)
        assertThat(phone.others(here).single().fraction).isEqualTo(0.4)
    }

    @Test
    fun `what the reader has answered about a device holds until it moves`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        fun tablet(fraction: Double, seenAt: Long) = RemotePlace("server", null, Text, fraction, null, null, seenAt)
        home.put(tablet(0.5, 10))
        phone.syncing.check(war)
        assertThat(phone.others(war).single().answered).isFalse()
        phone.database.places().answered(war)
        // The server's clock is measured anew each time.
        home.put(tablet(0.5, 20))
        phone.syncing.check(war)
        assertThat(phone.others(war).single().answered).isTrue()
        assertThat(phone.others(war).single().seenAt).isEqualTo(20)
        home.put(tablet(0.51, 30))
        phone.syncing.check(war)
        assertThat(phone.others(war).single().answered).isFalse()
    }

    @Test
    fun `a phone that comes online with an older place leaves the later one on the server`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.reads(here, 0.5)
        time.pass(10)
        tablet.reads(there, 0.2)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(home.places.single().fraction).isEqualTo(0.2)
        assertThat(phone.others(here).single().fraction).isEqualTo(0.2)
    }

    @Test
    fun `what else is kept the same is asked too, and tried again when that failed`() = runBlocking<Unit> {
        val phone = phone("Phone")
        assertThat(phone.syncing.all()).isTrue()
        phone.others = { false }
        assertThat(phone.syncing.all()).isFalse()
    }

    @Test
    fun `offline everything waits, and goes when the server is back`() = runBlocking<Unit> {
        val phone = phone()
        val (war, emma) = phone.has() to phone.has("Emma")
        home.offline = true
        phone.reads(war, 0.1)
        phone.reads(emma, 0.2)
        phone.progress.stopped()
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.NoAnswer)
        assertThat(phone.syncing.checkedAt(war).first()).isNull()
        assertThat(phone.plans).isEqualTo(1)
        assertThat(phone.syncing.all()).isFalse()
        home.offline = false
        assertThat(phone.start().all()).isTrue()
        assertThat(home.sent.filter { it.startsWith("Text") }).hasSize(2)
        assertThat(phone.database.exchanges().waiting()).isEmpty()
    }

    @Test
    fun `text and recording of one book are one place where the server knows how they run`() = runBlocking<Unit> {
        home.aligned = true
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.hears(here, 0.5)
        assertThat(phone.mine(here, Text)!!.at).isEmpty()
        phone.syncing.check(here)
        val word = FakeServer.wordAt(3_000_000)
        assertThat(phone.mine(here, Text)!!.at).isEqualTo(word)
        assertThat(home.sent).hasSize(1)
        tablet.syncing.check(there)
        assertThat(tablet.others(there).associate { it.kind to it.at }).containsExactly(Audio, "3000000", Text, word)
        // And back: who reads on is heard from the same word.
        time.pass(5)
        tablet.reads(there, 0.6)
        tablet.syncing.check(there)
        assertThat(tablet.mine(there, Audio)!!.at).isEqualTo("3600000")
        phone.syncing.check(here)
        phone.syncing.check(here)
        assertThat(phone.others(here).associate { it.kind to it.at })
            .containsExactly(Audio, "3600000", Text, FakeServer.wordAt(3_600_000))
        assertThat(home.sent).hasSize(2)
    }

    @Test
    fun `where the server doesn't know that, both places are told, the text only by how far it is`() =
        runBlocking<Unit> {
            val phone = phone()
            val war = phone.has()
            phone.hears(war, 0.5)
            phone.syncing.check(war)
            assertThat(home.sent).containsExactly("Audio 0.5 3000000", "Text 0.5")
            assertThat(phone.mine(war, Text)!!.at).isEmpty()
        }

    @Test
    fun `a place in another file is told by how far it is`() = runBlocking<Unit> {
        val phone = phone()
        phone.has(from = "folder", files = arrayOf(TestPhone.Epub.copy(bytes = 99)))
        val war = phone.has(files = arrayOf(TestPhone.M4b, TestPhone.Epub))
        val copies = phone.database.books().copies(war)
        assertThat(copies.map { it.source }.distinct()).hasSize(2)
        phone.reads(war, 0.3)
        phone.syncing.check(war)
        assertThat(home.sent).containsExactly("Text 0.3")
    }

    @Test
    fun `a phone whose clock is slow tells the time as the server has it`() = runBlocking<Unit> {
        val hour = 3_600_000L
        val clocks = ServerClocks()
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse(headers = Headers.headersOf("Date", dateIn(hour))))
            OkHttpClient.Builder().addInterceptor(clocks).build()
                .newCall(Request.Builder().url(server.url("/")).build()).execute().close()
            val tablet = phone("Tablet")
            val phone = TestPhone(
                "Phone",
                mapOf("home" to home),
                time,
                null,
                scope,
                -hour,
                clocks
            ).also { phones += it }
            phone.database.connections().put(Connected("home", "k", "Home", server.url("/").toString(), addedAt = 1))
            val (here, there) = phone.has() to tablet.has()
            tablet.reads(there, 0.2)
            tablet.syncing.check(there)
            time.pass(10)
            phone.reads(here, 0.5)
            phone.syncing.check(here)
            assertThat(home.places.single().fraction).isEqualTo(0.5)
            // By the slow phone's own clock the tablet was there ten minutes before it.
            val between = phone.mine(here, Text)!!.seenAt - phone.others(here).single().seenAt
            assertThat(between.toDouble()).isWithin(5_000.0).of(600_000.0)
        }
    }

    @Test
    fun `what was read on is where to go on, when the server can't move the recording along`() = runBlocking<Unit> {
        home.aligned = true
        val phone = phone()
        phone.has(from = "folder", files = arrayOf(TestPhone.Epub.copy(bytes = 99)))
        val war = phone.has(files = arrayOf(TestPhone.M4b, TestPhone.Epub))
        phone.hears(war, 0.1)
        phone.syncing.check(war)
        val heard = phone.mine(war, Audio)!!
        time.pass(5)
        phone.reads(war, 0.5)
        phone.syncing.check(war)
        phone.syncing.check(war)
        assertThat(home.sent.last()).isEqualTo("Text 0.5")
        // The voice goes on from the later of the two, and only what was moved along is as late as the page.
        assertThat(phone.mine(war, Audio)).isEqualTo(heard)
        assertThat(phone.mine(war, Text)!!.seenAt - heard.seenAt).isEqualTo(5 * 60_000)
    }

    @Test
    fun `a place from a phone whose clock was ahead isn't in the way of the others`() = runBlocking<Unit> {
        val year = 365 * 24 * 60 * 60_000L
        val wrong = TestPhone("Wrong", mapOf("home" to home), time, null, scope, year).also { phones += it }
        val phone = phone()
        val (there, here) = wrong.has() to phone.has()
        wrong.reads(there, 0.1)
        wrong.clock.wrong = 0
        time.pass(1)
        wrong.syncing.check(there)
        assertThat(home.places.single().seenAt).isAtMost(phone.clock.millis())
        time.pass(1)
        phone.reads(here, 0.4)
        phone.syncing.check(here)
        assertThat(home.places.single().fraction).isEqualTo(0.4)
    }

    @Test
    fun `nor is one that another app has told the server so`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        home.put(RemotePlace("server", null, Text, 0.1, "x", null, phone.clock.millis() + 1_000_000_000))
        time.pass(1)
        phone.reads(war, 0.4)
        time.pass(1)
        phone.syncing.check(war)
        assertThat(home.places.single().fraction).isEqualTo(0.4)
        assertThat(phone.others(war).single().fraction).isEqualTo(0.1)
    }

    private fun dateIn(millis: Long) = DateTimeFormatter.RFC_1123_DATE_TIME
        .format(Instant.ofEpochMilli(System.currentTimeMillis() + millis).atOffset(ZoneOffset.UTC))

    // ---- Our own server

    @Test
    fun `a book from two different sources is one on our server, with the name of each device`() = runBlocking<Unit> {
        val phone = phone(servers = emptyMap(), ours = ours)
        val tablet = phone("Tablet", mapOf("other" to FakeServer()), ours)
        val (here, there) = phone.has(from = "folder") to tablet.has(from = "other")
        tablet.reads(there, 0.4)
        tablet.syncing.check(there)
        assertThat(phone.syncing.check(here)).isEqualTo(Checked.Answered)
        val other = phone.others(here).single()
        assertThat(other.deviceName to other.fraction).isEqualTo("Tablet" to 0.4)
        // From here nobody can tell whether it is the same file.
        assertThat(other.copy).isNull()
    }

    @Test
    fun `when both servers tell of one device it counts once`() = runBlocking<Unit> {
        home.aligned = true
        val (phone, tablet) = phone(ours = ours) to phone("Tablet", ours = ours)
        val (here, there) = phone.has() to tablet.has()
        tablet.hears(there, 0.5)
        tablet.syncing.check(there)
        assertThat(ours.places.map { it.kind }).containsExactly(Audio)
        assertThat(home.places).hasSize(2)
        phone.syncing.check(here)
        phone.syncing.check(here)
        val others = phone.others(here)
        assertThat(others.map { it.deviceName }).containsExactly("Tablet", "Tablet")
        // The exact word comes from the one server, whose it is from the other.
        assertThat(others.find { it.kind == Text }!!.at).isEqualTo(FakeServer.wordAt(3_000_000))
        assertThat(others.find { it.kind == Audio }!!.copy).isNotNull()
    }

    @Test
    fun `one server that is away doesn't keep the other from knowing, and gets it later, once`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has()
        ours.offline = true
        phone.reads(war, 0.1)
        phone.progress.stopped()
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.Answered)
        assertThat(phone.plans).isEqualTo(1)
        assertThat(phone.database.exchanges().waiting()).containsExactly(war)
        ours.offline = false
        phone.syncing.all()
        assertThat(ours.sent).hasSize(1)
        assertThat(home.sent).hasSize(1)
        assertThat(phone.database.exchanges().waiting()).isEmpty()
    }

    // ---- What the reader lets a source do

    @Test
    fun `a source keeps only what the reader lets it`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has()
        phone.settings.set(SourceChoices("home").places, false)
        phone.reads(war, 0.1)
        phone.marks(war, "words")
        time.pass(1)
        phone.reads(war, 0.2)
        phone.progress.stopped()
        phone.syncing.check(war)
        assertThat(home.sent.map { it.substringBefore(' ') }).containsExactly("time")
        assertThat(ours.sent).isEmpty()
        phone.settings.set(SourceChoices("home").stats, false)
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.NoServer)
    }

    // ---- Notes

    @Test
    fun `notes go both ways, and so does taking them away`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.marks(here, "a", "mine")
        phone.syncing.check(here)
        tablet.syncing.check(there)
        assertThat(tablet.notes(there)).containsExactly("a", "mine")
        tablet.marks(there, "b")
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(phone.notes(here)).containsExactly("a", "mine", "b", null)
        time.pass(1)
        phone.writes(here, "b", null, gone = true)
        phone.syncing.check(here)
        tablet.syncing.check(there)
        assertThat(tablet.notes(there)).containsExactly("a", "mine")
        time.pass(1)
        tablet.writes(there, "a", "mine", gone = true)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(phone.notes(here)).isEmpty()
        assertThat(home.marks).isEmpty()
        assertThat(home.sent).hasSize(4)
    }

    @Test
    fun `of two changes of a note the later wins, and the other's words are kept below it`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.marks(here, "a", "first")
        phone.syncing.check(here)
        tablet.syncing.check(there)
        time.pass(1)
        phone.writes(here, "a", "from the phone")
        time.pass(1)
        tablet.writes(there, "a", "from the tablet")
        tablet.syncing.check(there)
        phone.syncing.check(here)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        val both = "from the tablet\n\nfrom the phone"
        assertThat(phone.notes(here)).containsExactly("a", both)
        assertThat(tablet.notes(there)).containsExactly("a", both)
        assertThat(home.marks.single().mark.note).isEqualTo(both)
    }

    @Test
    fun `a note that was changed elsewhere isn't thrown away unread`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.marks(here, "a", "first")
        phone.syncing.check(here)
        tablet.syncing.check(there)
        tablet.writes(there, "a", "much more")
        tablet.syncing.check(there)
        time.pass(1)
        phone.writes(here, "a", "first", gone = true)
        phone.syncing.check(here)
        assertThat(phone.notes(here)).containsExactly("a", "much more")
        // The other way round: gone there, changed here.
        tablet.syncing.check(there)
        tablet.writes(there, "a", "much more", gone = true)
        tablet.syncing.check(there)
        phone.writes(here, "a", "and more")
        phone.syncing.check(here)
        tablet.syncing.check(there)
        assertThat(tablet.notes(there)).containsExactly("a", "and more")
    }

    @Test
    fun `a book the server has under a new number loses no notes`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.marks(war, "a", "mine")
        phone.syncing.check(war)
        home.marks.clear()
        phone.database.books().add(
            "home",
            listOf(FoundBook("new", "War", "Leo", listOf(TestPhone.Epub))),
            now = 2
        )
        phone.database.books().dropUnseen("home", 2, keepSaved = false)
        phone.syncing.check(war)
        assertThat(phone.notes(war)).containsExactly("a", "mine")
        assertThat(home.marks).hasSize(1)
    }

    @Test
    fun `a bookmark made while listening stays one where the server knows only its second`() = runBlocking<Unit> {
        home.wholeSeconds = true
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.bookmarks(here, 12_345)
        repeat(3) { phone.syncing.check(here) }
        assertThat(phone.marksOf(here).map { it.at }).containsExactly("12345")
        assertThat(home.sent).hasSize(1)
        tablet.syncing.check(there)
        assertThat(tablet.marksOf(there).map { it.at }).containsExactly("12000")
        // Taken away there, it goes here.
        home.marks.clear()
        phone.syncing.check(here)
        assertThat(phone.marksOf(here)).isEmpty()
    }

    @Test
    fun `two bookmarks in one second stay two`() = runBlocking<Unit> {
        home.wholeSeconds = true
        val phone = phone()
        val war = phone.has()
        phone.bookmarks(war, 12_100)
        phone.bookmarks(war, 12_900)
        repeat(3) { phone.syncing.check(war) }
        assertThat(phone.marksOf(war).map { it.at }).containsExactly("12100", "12900")
        assertThat(home.sent).hasSize(2)
    }

    @Test
    fun `a note stays when the line is cut before the server, which keeps none, is looked at again`() =
        runBlocking<Unit> {
            home.keepsNotes = false
            val phone = phone()
            val war = phone.has()
            phone.marks(war, "a", "remember this")
            home.offlineAfter = 1
            phone.syncing.check(war)
            assertThat(home.marks).hasSize(1)
            home.offline = false
            repeat(2) { phone.syncing.check(war) }
            assertThat(phone.notes(war)).containsExactly("a", "remember this")
            assertThat(home.sent).hasSize(1)
        }

    @Test
    fun `what another device wrote after such a cut is not overlooked`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.marks(war, "a", "first")
        home.offlineAfter = 1
        phone.syncing.check(war)
        home.offline = false
        home.marks.replaceAll { it.copy(mark = it.mark.copy(note = "first, and more")) }
        phone.syncing.check(war)
        assertThat(phone.notes(war)).containsExactly("a", "first, and more")
    }

    @Test
    fun `another account on the server has other notes, and takes none away`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        val connected = Connected("home", "k", "Home", "https://home.example/", "admin", addedAt = 1)
        phone.database.connections().put(connected)
        phone.reads(war, 0.1)
        phone.marks(war, "a", "mine")
        phone.syncing.check(war)
        assertThat(home.marks).hasSize(1)
        // The same server, as somebody else sees it.
        home.marks.clear()
        home.places.clear()
        phone.database.connections().put(connected.copy(user = "me"))
        phone.syncing.check(war)
        assertThat(phone.notes(war)).containsExactly("a", "mine")
        assertThat(home.marks.single().mark.note).isEqualTo("mine")
        assertThat(home.places.single().fraction).isEqualTo(0.1)
    }

    @Test
    fun `another server may give its notes the numbers the old one gave`() = runBlocking<Unit> {
        val servers = mutableMapOf("home" to FakeServer())
        val phone = phone(servers = servers)
        val connected = Connected("home", "k", "Home", "https://old.example/", "me", addedAt = 1)
        phone.database.connections().put(connected)
        val (war, emma) = phone.has() to phone.has("Emma")
        servers.getValue("home").marks += note("1", "of old")
        phone.syncing.check(war)
        assertThat(phone.notes(war)).containsExactly("of old", null)
        val new = FakeServer().also { servers["home"] = it }
        new.marks += note("1", "of new")
        phone.database.connections().put(connected.copy(address = "https://new.example/"))
        repeat(2) { phone.syncing.check(emma) }
        assertThat(phone.notes(emma)).containsExactly("of new", null)
        assertThat(phone.notes(war)).containsExactly("of old", null)
        // It is still known by the server's number.
        new.marks.clear()
        phone.syncing.check(emma)
        assertThat(phone.notes(emma)).isEmpty()
        assertThat(new.sent).isEmpty()
    }

    private fun note(id: String, text: String) = RemoteMark(
        id,
        Mark(id, 0, MarkKind.Highlight, at = "epubcfi($text)", fraction = 0.1, text = text, madeAt = 1),
        changedAt = 1
    )

    @Test
    fun `a source that is changed while it is asked is asked again later`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        val connected = Connected("home", "k", "Home", "https://home.example/", "admin", addedAt = 1)
        phone.database.connections().put(connected)
        phone.marks(war, "a", "mine")
        phone.syncing.check(war)
        phone.opening = {
            phone.opening = {}
            phone.database.connections().put(connected.copy(user = "me"))
            home.marks.clear()
        }
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.NoAnswer)
        assertThat(phone.notes(war)).containsExactly("a", "mine")
        phone.syncing.check(war)
        assertThat(home.marks).hasSize(1)
    }

    // ---- Reading time

    @Test
    fun `a sitting is sent when it is over, once`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.reads(war, 0.1)
        time.pass(2)
        phone.reads(war, 0.11)
        phone.syncing.check(war)
        assertThat(home.sittings).isEmpty()
        phone.progress.stopped()
        repeat(2) { phone.syncing.check(war) }
        assertThat(home.sittings.single().millis).isEqualTo(120_000)
    }

    // ---- Accidents

    @Test
    fun `wherever the line is cut, everything arrives in the end, and nothing is doubled`() = runBlocking<Unit> {
        // Cut before the first thing that is sent, before the second, and so on, and the app starts anew each time.
        for (cut in 1..5) {
            val server = FakeServer()
            val phone = phone("Phone $cut", mapOf("home" to server), ours)
            val war = phone.has()
            phone.reads(war, 0.1)
            time.pass(2)
            phone.hears(war, 0.2)
            time.pass(1)
            phone.hears(war, 0.21)
            phone.progress.stopped()
            phone.marks(war, "a", "x")
            phone.marks(war, "b")
            var left = cut
            server.before = { if (--left == 0) throw SourceProblem.Unreachable("home", 1) }
            phone.start().check(war)
            server.before = {}
            phone.start().all()
            phone.start().all()
            assertThat(server.sent).containsNoDuplicates()
            assertThat(server.places.map { it.kind }).containsExactly(Text, Audio)
            assertThat(server.marks.map { it.mark.text }).containsExactly("a", "b")
            assertThat(server.sittings).hasSize(1)
            assertThat(phone.notes(war)).hasSize(2)
            assertThat(phone.database.exchanges().waiting()).isEmpty()
        }
    }

    @Test
    fun `what the reader does while a server is asked isn't lost`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.reads(war, 0.1)
        phone.marks(war, "a", "old")
        home.before = {
            home.before = {}
            runBlocking {
                time.pass(1)
                phone.reads(war, 0.3)
                phone.writes(war, "a", "new")
            }
        }
        phone.syncing.check(war)
        assertThat(phone.database.exchanges().waiting()).containsExactly(war)
        phone.syncing.all()
        assertThat(phone.mine(war, Text)!!.fraction).isEqualTo(0.3)
        assertThat(home.places.single().fraction).isEqualTo(0.3)
        assertThat(home.marks.single().mark.note).isEqualTo("new")
    }

    // ---- When

    @Test
    fun `closing the book is enough`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.syncing.start()
        // Until it listens.
        while (home.sent.isEmpty()) {
            phone.reads(war, 0.1)
            phone.progress.stopped()
            delay(20)
        }
        assertThat(home.places.single().fraction).isEqualTo(0.1)
    }

    @Test
    fun `without an answer nothing says it was checked, and without a server nothing is asked`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        home.offline = true
        assertThat(phone.syncing.check(war)).isEqualTo(Checked.NoAnswer)
        assertThat(phone.syncing.checkedAt(war).first()).isNull()
        val folder = phone.has("Emma", from = "folder")
        assertThat(phone.syncing.check(folder)).isEqualTo(Checked.NoServer)
        assertThat(phone.plans).isEqualTo(1)
    }

    @Test
    fun `coming back a moment later asks nothing again`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.reads(war, 0.1)
        phone.progress.stopped()
        phone.syncing.all(since = 60_000)
        home.put(RemotePlace("tablet", null, Text, 0.5, "x", null, 1))
        phone.syncing.all(since = 60_000)
        assertThat(phone.others(war)).isEmpty()
        time.pass(2)
        phone.syncing.all(since = 60_000)
        assertThat(phone.others(war)).hasSize(1)
    }
}
