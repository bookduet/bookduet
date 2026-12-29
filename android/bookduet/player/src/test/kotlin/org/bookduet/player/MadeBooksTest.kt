package org.bookduet.player

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.sources.Ahead
import org.bookduet.sources.Ahead.Progress
import org.bookduet.sources.SourceProblem
import org.bookduet.store.FoundFile
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Android finds the rest of the app through. */
class AppWithMadeBooks :
    Application(),
    HasMadeBooks {
    override lateinit var madeBooks: MadeBooks
}

@RunWith(RobolectricTestRunner::class)
@Config(application = AppWithMadeBooks::class)
class MadeBooksTest {
    private val app = ApplicationProvider.getApplicationContext<AppWithMadeBooks>()
    private val listener = Listener()
    private val narrations = listener.narrations
    private val reader = TestReader().also { listener.server.reader = it }
    private val work = listener.book(listener.chapters())
    private val narrating = Narrating("home", work, "anna")
    private val wishes = listener.sentences.of(narrating).wishes

    @After
    fun close() = listener.close()

    private fun make(bring: Boolean = true) = waitFor { narrations.make(work, atNight = false, bring) }

    private fun made(state: Ahead.State, vararg made: Double) {
        reader.now = Progress(state, made.toList())
    }

    private fun bring() = waitFor { listener.made.bring(narrating) }

    private fun saidOf(chapter: Int) = listener.server.said.count { (_, text) -> "$chapter" in text }

    private fun states() = waitFor { narrations.of(work).first() }!!.chapters.map { it.state }

    @Test
    fun `chapters come as they are made, without anybody looking`() {
        make()
        assertThat(listener.planned).containsExactly(narrating to true)
        assertThat(listener.awaited.get()).isEqualTo(1)
        assertThat(bring()).isFalse()
        assertThat(listener.server.said).isEmpty()

        made(Ahead.State.Making, 1.0, 0.9, 0.0)
        assertThat(bring()).isFalse()
        assertThat(saidOf(1)).isEqualTo(5)
        assertThat(listener.server.said).hasSize(5)
        assertThat(listener.told).isEmpty()

        // Neither without Wi-Fi nor while the server is away does it give up.
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        listener.network.isThere = false
        assertThat(bring()).isFalse()
        listener.network.isThere = true
        reader.problem = SourceProblem.Unreachable("home", null)
        assertThat(bring()).isFalse()
        reader.problem = null
        assertThat(listener.server.said).hasSize(5)
        assertThat(bring()).isTrue()
        assertThat(states()).containsExactly(State.Saved, State.Saved, State.Saved)
        soon("word of it") { listener.told == listOf(work) }
        assertThat(bring()).isTrue()
        assertThat(listener.server.said).hasSize(15)
    }

    @Test
    fun `chapters come while the reader looks on`() {
        make()
        made(Ahead.State.Making, 1.0, 0.0, 0.0)
        val looking = listener.scope.launch { narrations.of(work).collect {} }
        soon("the first") { saidOf(1) == 5 }
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        soon("the rest") { listener.told == listOf(work) }
        looking.cancel()
    }

    @Test
    fun `nothing comes that isn't wanted, or not any more`() {
        make(bring = false)
        assertThat(listener.planned).isEmpty()
        make()
        waitFor { narrations.stopMaking(work) }
        assertThat(wishes.all()).isEmpty()

        // Stopped by another device: only what is made comes.
        make()
        made(Ahead.State.Stopped, 1.0, 0.5, 0.0)
        assertThat(bring()).isTrue()
        assertThat(listener.server.said).hasSize(5)
        assertThat(wishes.all()).isEmpty()

        make()
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        make(bring = false)
        waitFor { narrations.of(work).first { it!!.ahead != Narrated.Ahead.No } }
        assertThat(bring()).isTrue()
        assertThat(listener.server.said).hasSize(5)
    }

    @Test
    fun `a chapter that can't come isn't waited for without end`() {
        make()
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        listener.server.unsayable = "Sentence 2-3."
        assertThat(bring()).isTrue()
        assertThat(states()).containsExactly(State.Saved, State.Failed, State.Saved)

        // The reader has taken the server away, and keeps the book.
        make()
        listener.isConnected = false
        assertThat(bring()).isTrue()
        assertThat(wishes.all()).isEmpty()
    }

    @Test
    fun `what was asked for stays so when another copy is read`() {
        make()
        val epub = FoundFile("fb2", saved = listener.chapters("Other").saved)
        waitFor { listener.database.books().add("phone", listOf(foundBook("Book", epub)), 2) }
        val another = waitFor { listener.database.books().copies(work) }.single { it.source == "phone" }
        val place = Place(work, Place.ThisDevice, PlaceKind.Text, 0.1, "", seenAt = 1, copy = another.id)
        waitFor { listener.database.places().put(place) }
        assertThat(states()).hasSize(3)
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        assertThat(bring()).isTrue()
        assertThat(listener.server.said).hasSize(15)
        assertThat(listener.server.said.none { (_, text) -> "Other" in text }).isTrue()
    }

    @Test
    fun `it ends when Wi-Fi does, or when the reader stops it, but not what was asked for at once`() {
        listener.server.slow = "Sentence 2-3."
        make()
        waitFor { narrations.save(work, listOf(2)) }
        soon("the third") { states()[2] == State.Saved }
        make()
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        val looking = listener.scope.launch { narrations.of(work).collect {} }
        soon("the second") { states()[0] == State.Saved && states()[1] is State.Coming }
        waitFor { narrations.stopMaking(work) }
        assertThat(states()[1]).isEqualTo(State.OnServer(1.0))
        looking.cancel()
        assertThat(listener.told).isEmpty()

        make()
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        listener.server.slow = null
        listener.server.onSay = { if (it == "Sentence 2-3.") listener.network.isThere = false }
        assertThat(bring()).isFalse()
        assertThat(listener.server.said.map { it.second }).containsNoneOf("Sentence 2-4.", "Sentence 2-5.")
        assertThat(wishes.onceMade().map { it.number }).containsExactly(1)
    }

    @Test
    fun `what Android ends goes on the next time`() {
        make()
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        listener.server.slow = "Sentence 2-3."
        val job = listener.scope.launch { listener.made.bring(narrating) }
        soon("the second") { states()[1] is State.Coming && waitFor { wishes.onceMade() }.size == 2 }
        job.cancel()
        soon("the end") { waitFor { job.join(); true } }
        listener.server.slow = null
        assertThat(wishes.onceMade()).hasSize(2)
        assertThat(bring()).isTrue()
        assertThat(states()).containsExactly(State.Saved, State.Saved, State.Saved)
    }

    @Test
    fun `Android starts it when there is Wi-Fi, and again until all is there`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        repeat(2) { AndroidBringingJobs(app).plan("home", work, "anna", wifiOnly = true) }
        val planned = WorkManager.getInstance(app).getWorkInfosForUniqueWork("bring home $work anna").get().single()
        assertThat(planned.constraints.requiredNetworkType).isEqualTo(NetworkType.UNMETERED)

        make()
        app.madeBooks = listener.made
        fun run() = waitFor {
            TestListenableWorkerBuilder<BringingJob>(app)
                .setInputData(workDataOf("source" to "home", "work" to work, "voice" to "anna")).build().doWork()
        }
        assertThat(run()).isEqualTo(Result.retry())
        made(Ahead.State.Ready, 1.0, 1.0, 1.0)
        assertThat(run()).isEqualTo(Result.success())
    }
}
