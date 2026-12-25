package org.bookduet.library.sync

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.bookduet.sources.Finish
import org.bookduet.sources.RemotePlace
import org.bookduet.store.PlaceKind.Audio
import org.bookduet.store.PlaceKind.Text
import org.bookduet.store.Reading
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** That a book is finished, or isn't any more, on all of the reader's devices. */
@RunWith(RobolectricTestRunner::class)
class FinishedTest {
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

    private suspend fun TestPhone.finishes(work: Long) {
        time.pass(1)
        opinions.finish(listOf(work))
    }

    private suspend fun TestPhone.opensAgain(work: Long) {
        time.pass(1)
        opinions.notFinished(listOf(work))
    }

    @Test
    fun `finished on one is finished on the other, and opened again too, wherever it is kept`() = runBlocking<Unit> {
        val servers = mapOf(
            "our own" to (null to FakeServer(eachDevice = true)),
            "one with a mark beside the place" to (FakeServer() to null),
            "one that only knows the last page" to (FakeServer().apply { endIsFinished = true } to null)
        )
        servers.entries.forEachIndexed { number, (what, both) ->
            val (home, ours) = both
            val sources = mapOf("home" to (home ?: FakeServer()))
            val from = if (home == null) "folder" else "home"
            val (phone, tablet) = phone("P$number", sources, ours) to phone("T$number", sources, ours)
            val (here, there) = phone.has(from = from) to tablet.has(from = from)
            tablet.reads(there, 0.2)
            tablet.syncing.check(there)
            time.pass(1)
            phone.reads(here, 0.9)
            phone.syncing.check(here)
            tablet.syncing.check(there)
            phone.finishes(here)
            phone.syncing.check(here)
            tablet.syncing.check(there)
            assertWithMessage(what).that(tablet.isFinished(there)).isTrue()
            assertWithMessage(what).that(tablet.reading(there)!!.finishedAt).isEqualTo(phone.reading(here)!!.finishedAt)
            assertWithMessage(what).that(tablet.reading(there)!!.fraction).isEqualTo(1.0)
            // Everyone's own place stays.
            assertWithMessage(what).that(tablet.mine(there, Text)!!.fraction).isEqualTo(0.2)
            assertWithMessage(what).that(phone.mine(here, Text)!!.fraction).isEqualTo(0.9)
            assertWithMessage(what).that(phone.others(here).map { it.fraction }.filter { it > 0.2 }).isEmpty()

            phone.opensAgain(here)
            phone.syncing.check(here)
            tablet.syncing.check(there)
            assertWithMessage(what).that(tablet.isFinished(there)).isFalse()
            assertWithMessage(what).that(tablet.reading(there)!!.fraction).isEqualTo(0.2)
            assertWithMessage(what).that(phone.isFinished(here)).isFalse()
            val kept = checkNotNull(home ?: ours)
            assertWithMessage(what).that(kept.places.maxOf { it.fraction }).isEqualTo(0.9)
            // All is said: nothing is sent again.
            val sent = kept.sent.size
            repeat(2) {
                phone.syncing.all()
                tablet.syncing.all()
            }
            assertWithMessage(what).that(kept.sent).hasSize(sent)
        }
    }

    @Test
    fun `said without a connection it goes later, and so does taking it back`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has()
        ours.offline = true
        val undo = phone.opinions.finish(listOf(war))
        assertThat(phone.syncing.all()).isFalse()
        assertThat(home.finish).isNotNull()
        assertThat(phone.reading(war)!!.finishSaidAt).isNotNull()
        ours.offline = false
        assertThat(phone.start().all()).isTrue()
        assertThat(ours.finish!!.at).isEqualTo(phone.reading(war)!!.finishedAt)
        assertThat(home.sent).containsExactly("finished")
        assertThat(phone.reading(war)!!.finishSaidAt).isNull()
        time.pass(1)
        undo.undo()
        phone.syncing.all()
        assertThat(home.finish).isNull()
        assertThat(ours.finish!!.at).isNull()
    }

    @Test
    fun `it is told by itself, wherever it was said`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        phone.syncing.start()
        phone.opinions.finish(listOf(war))
        val end = System.nanoTime() + 5_000_000_000
        while (phone.reading(war)!!.finishSaidAt != null && System.nanoTime() < end) delay(10)
        assertThat(home.sent).containsExactly("finished")
        home.offline = true
        phone.opensAgain(war)
        while (phone.plans == 0 && System.nanoTime() < end) delay(10)
        assertThat(phone.plans).isEqualTo(1)
    }

    @Test
    fun `books of a folder ask nobody, and nothing waits for them`() = runBlocking<Unit> {
        val phone = phone()
        val folder = phone.has(from = "folder")
        val war = phone.has("Peace")
        phone.opinions.finish(listOf(folder, war))
        assertThat(phone.database.exchanges().finishesSaid(listOf("home"))).containsExactly(war)
        phone.syncing.all()
        assertThat(home.sent).containsExactly("finished")
        // Our own server knows every book.
        phone("Tablet", ours = ours).let {
            it.opinions.finish(listOf(it.has(from = "folder")))
            it.syncing.all()
        }
        assertThat(ours.finish).isNotNull()
    }

    @Test
    fun `what a history told stays as it is, and is no news to a server`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has()
        val told = Reading(war, 1.0, finishedAt = 5)
        phone.database.readings().put(told)
        phone.syncing.check(war)
        phone.syncing.all()
        assertThat(home.sent + ours.sent).isEmpty()
        assertThat(phone.reading(war)).isEqualTo(told)
        // Nor when the book is read again.
        time.pass(1)
        phone.reads(war, 0.1)
        repeat(2) { phone.syncing.check(war) }
        assertThat(home.finish).isNull()
        assertThat(phone.reading(war)!!.finishedAt).isEqualTo(5)
    }

    @Test
    fun `reading a finished book again doesn't take away when it was finished`() = runBlocking<Unit> {
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.reads(here, 0.9)
        phone.syncing.check(here)
        time.pass(1)
        tablet.reads(there, 0.3)
        tablet.syncing.check(there)
        phone.finishes(here)
        phone.syncing.check(here)
        tablet.syncing.check(there)
        time.pass(60)
        phone.reads(here, 0.05)
        repeat(2) { phone.syncing.check(here) }
        repeat(2) { tablet.syncing.check(there) }
        // The server has it as one that is being read, and that is right.
        assertThat(home.finish).isNull()
        assertThat(phone.isFinished(here)).isTrue()
        assertThat(tablet.isFinished(there)).isTrue()
        assertThat(tablet.others(there).single().fraction).isEqualTo(0.05)
    }

    @Test
    fun `a book that is being read here isn't finished because it once was elsewhere`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        home.finish = Finish(5, 5)
        phone.reads(war, 0.3)
        phone.syncing.check(war)
        assertThat(phone.isFinished(war)).isFalse()
        // One that was never opened here is.
        val emma = phone.has("Emma")
        home.finish = Finish(5, 5)
        phone.syncing.check(emma)
        assertThat(phone.reading(emma)!!.finishedAt).isEqualTo(5)
        assertThat(phone.reading(emma)!!.startedAt).isNull()
    }

    @Test
    fun `of two words the later counts, whichever phone is online first`() = runBlocking<Unit> {
        val (phone, tablet) = phone(ours = ours) to phone("Tablet", ours = ours)
        val (here, there) = phone.has(from = "folder") to tablet.has(from = "folder")
        listOf(phone to here, tablet to there).forEach { (one, work) ->
            one.reads(work, 0.5)
            one.syncing.check(work)
        }
        phone.finishes(here)
        tablet.finishes(there)
        tablet.syncing.check(there)
        tablet.opensAgain(there)
        tablet.syncing.check(there)
        phone.syncing.check(here)
        assertThat(ours.finish!!.at).isNull()
        assertThat(phone.isFinished(here)).isFalse()
        assertThat(phone.reading(here)!!.fraction).isEqualTo(0.5)
    }

    @Test
    fun `what one server says is passed on to the other`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has()
        phone.hears(war, 0.5)
        phone.syncing.check(war)
        time.pass(1)
        home.finish = Finish(phone.clock.millis(), phone.clock.millis())
        repeat(2) { phone.syncing.all() }
        assertThat(ours.finish?.at).isEqualTo(home.finish!!.at)
        assertThat(phone.reading(war)!!.finishSaidAt).isNull()
        time.pass(1)
        ours.finish = Finish(null, phone.clock.millis())
        phone.syncing.check(war)
        assertThat(phone.isFinished(war)).isFalse()
        assertThat(home.finish).isNull()
    }

    @Test
    fun `a place from before doesn't open the book again`() = runBlocking<Unit> {
        home.endIsFinished = true
        val (phone, tablet) = phone() to phone("Tablet")
        val (here, there) = phone.has() to tablet.has()
        phone.reads(here, 0.3)
        time.pass(1)
        tablet.reads(there, 0.8)
        tablet.syncing.check(there)
        phone.finishes(here)
        repeat(3) { phone.syncing.check(here) }
        assertThat(home.finish).isNotNull()
        assertThat(home.sent.last()).isEqualTo("finished")
    }

    @Test
    fun `our server may lose what it knew, and nothing is lost here`() = runBlocking<Unit> {
        val phone = phone(ours = ours)
        val war = phone.has(from = "folder")
        phone.finishes(war)
        phone.syncing.check(war)
        assertThat(ours.finish).isNotNull()
        ours.finish = null
        repeat(2) { phone.syncing.check(war) }
        assertThat(phone.isFinished(war)).isTrue()
    }

    @Test
    fun `no book is finished in the future`() = runBlocking<Unit> {
        val phone = phone()
        val war = phone.has()
        home.finish = Finish(phone.clock.millis() + 1_000_000, phone.clock.millis() + 1_000_000)
        phone.syncing.check(war)
        assertThat(phone.reading(war)!!.finishedAt).isEqualTo(phone.clock.millis())
    }

    @Test
    fun `the last page is finished where the server says so, and its place is nobody else's`() = runBlocking<Unit> {
        home.endIsFinished = true
        val phone = phone()
        val war = phone.has()
        phone.hears(war, 0.6)
        phone.reads(war, 0.7)
        phone.syncing.check(war)
        phone.finishes(war)
        repeat(3) { phone.syncing.check(war) }
        assertThat(phone.others(war)).isEmpty()
        assertThat(phone.mine(war, Audio)!!.fraction).isEqualTo(0.6)
        // Where the tablet was at that time isn't forgotten.
        time.pass(1)
        home.put(RemotePlace("server", null, Text, 0.8, null, null, phone.clock.millis()))
        phone.syncing.check(war)
        assertThat(phone.others(war).single().fraction).isEqualTo(0.8)
    }
}
