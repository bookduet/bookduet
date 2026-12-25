package org.bookduet.library.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.bookduet.library.Choices
import org.bookduet.library.RoomOpinions
import org.bookduet.library.Settings
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceProblem
import org.bookduet.store.DuetDatabase
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Staying signed in to a service, and sending it ratings. */
@RunWith(RobolectricTestRunner::class)
class AccountTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private var now = Instant.ofEpochMilli(1_797_000_000_000)
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
    }
    private val secrets = object : Secrets {
        val kept = mutableMapOf<String, Map<String, String>>()
        override suspend fun of(source: String) = kept[source].orEmpty()
        override suspend fun keep(source: String, secrets: Map<String, String>) = kept.set(source, secrets)
        override suspend fun forget(source: String) {
            kept -= source
        }
    }

    /** Gives a new key each time, and writes down what it is told. */
    private inner class Service : HistoryFormat, Account, SignIn {
        override val id = "service"
        override val name = android.R.string.ok
        override val account = this
        override val secrets = id
        override val signIn = this
        override val possible = true
        var problem: SourceProblem? = null
        val renewed = mutableListOf<String>()
        val rated = mutableListOf<RatedBook>()
        val renewing = CompletableDeferred<Unit>()
        var goOn = CompletableDeferred(Unit)

        override suspend fun read(token: String) = emptyList<FoundPast>()
        override suspend fun begin(toRate: Boolean) = error("unused")
        override suspend fun finish(code: SignIn.Code) = error("unused")

        override suspend fun rate(token: String, book: RatedBook): Boolean {
            problem?.let { throw it }
            return rated.add(book)
        }

        override suspend fun renew(renew: String): Tokens {
            problem?.let { throw it }
            renewing.complete(Unit)
            goOn.await()
            renewed += renew
            return Tokens("token ${renewed.size + 1}", "renew ${renewed.size + 1}", WeekSeconds)
        }

        override suspend fun leave(renew: String) {
            renewed += "left $renew"
        }
    }

    private val service = Service()
    private val login = AccountLogin(secrets, clock)
    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private val settings = Settings(database.settings())
    private val sends =
        SendsRatings(setOf(service), login, settings, database.books(), database.readings(), scope)
    private val opinions = RoomOpinions(database.readings(), database.places(), clock, sends)

    @After
    fun close() = database.close()

    private suspend fun signIn(toRate: Boolean = true) =
        login.keep(service, Tokens("token 1", "renew 1", WeekSeconds), toRate)

    /** Until all that was started is done. */
    private suspend fun settle() = scope.coroutineContext.job.children.toList().joinAll()

    private suspend fun book(title: String): Long {
        database.books().add("home", listOf(FoundBook(title, title, "Someone", listOf(FoundFile("epub")))), 1)
        return database.books().search(title).single().id
    }

    @Test
    fun `a key is changed for a new one when it is a day old`() = runTest {
        signIn()
        assertThat(login.token(service)).isEqualTo("token 1")
        now += Duration.ofHours(25)
        assertThat(login.token(service)).isEqualTo("token 2")
        assertThat(login.token(service)).isEqualTo("token 2")
        now += Duration.ofHours(25)
        assertThat(login.token(service)).isEqualTo("token 3")
        assertThat(service.renewed).containsExactly("renew 1", "renew 2").inOrder()
        assertThat(login.of(service)).isEqualTo(AccountLogin.SignedIn(toRate = true))
    }

    @Test
    fun `without a network the old key goes on for as long as it lasts`() = runTest {
        signIn()
        service.problem = SourceProblem.Unreachable("service", null)
        now += Duration.ofDays(3)
        assertThat(login.token(service)).isEqualTo("token 1")
        now += Duration.ofDays(5)
        val _ = assertThrows(SourceProblem.Unreachable::class.java) { runBlocking { login.token(service) } }
        assertThat(login.of(service)).isNotNull()
    }

    @Test
    fun `one is signed out when the service says so, or when one leaves`() = runTest {
        val _ = assertThrows(SourceProblem.WrongLogin::class.java) { runBlocking { login.token(service) } }
        signIn()
        now += Duration.ofDays(3)
        service.problem = SourceProblem.WrongLogin()
        val _ = assertThrows(SourceProblem.WrongLogin::class.java) { runBlocking { login.token(service) } }
        assertThat(login.of(service)).isNull()
        signIn()
        login.leave(service)
        assertThat(service.renewed).containsExactly("left renew 1")
        assertThat(secrets.kept).isEmpty()
    }

    @Test
    fun `stars are sent from when the reader turns it on`() = runTest {
        signIn()
        val dune = book("Dune")
        opinions.rate(dune, 3)
        settle()
        assertThat(service.rated).isEmpty()
        settings.set(SendsRatings.wanted(service), true)
        opinions.finish(listOf(dune))
        val undo = opinions.rate(dune, 5)
        settle()
        opinions.rate(dune, 1, narrator = true)
        undo.undo()
        settle()
        assertThat(service.rated.map { it.stars to it.finished }).containsExactly(5 to true, 3 to true).inOrder()
        assertThat(service.rated.first().title).isEqualTo("Dune")
    }

    @Test
    fun `what couldn't be sent waits for the next start`() = runTest {
        signIn()
        settings.set(SendsRatings.wanted(service), true)
        service.problem = SourceProblem.Unreachable("service", null)
        opinions.rate(book("Dune"), 4)
        opinions.rate(book("Solaris"), 5)
        settle()
        assertThat(service.rated).isEmpty()
        service.problem = null
        sends.start()
        settle()
        sends.start()
        settle()
        assertThat(service.rated.map { it.title to it.stars }).containsExactly("Dune" to 4, "Solaris" to 5)
        assertThat(database.settings().all().first().map { it.value }).doesNotContain("Dune")
    }

    @Test
    fun `leaving while the key is being renewed leaves with the new key`() = runBlocking<Unit> {
        signIn()
        now += Duration.ofDays(2)
        service.goOn = CompletableDeferred()
        val asking = scope.launch { login.token(service) }
        service.renewing.await()
        val leaving = scope.launch { login.leave(service) }
        // Long enough for it to be done, if it doesn't wait.
        withTimeoutOrNull(200) { leaving.join() }
        service.goOn.complete(Unit)
        joinAll(asking, leaving)
        assertThat(login.of(service)).isNull()
        assertThat(service.renewed).containsExactly("renew 1", "left renew 2").inOrder()
    }

    @Test
    fun `nothing that waits is sent once the reader doesn't want it any more`() = runTest {
        signIn()
        settings.set(SendsRatings.wanted(service), true)
        service.problem = SourceProblem.Unreachable("service", null)
        val dune = book("Dune")
        opinions.rate(dune, 4)
        settle()
        settings.set(SendsRatings.wanted(service), false)
        opinions.rate(dune, 1)
        service.problem = null
        sends.start()
        settle()
        settings.set(SendsRatings.wanted(service), true)
        sends.start()
        settle()
        assertThat(service.rated).isEmpty()
    }

    @Test
    fun `what waits stays on this phone, since another numbers its books in its own way`() = runTest {
        signIn()
        settings.set(SendsRatings.wanted(service), true)
        service.problem = SourceProblem.Unreachable("service", null)
        val dune = book("Dune")
        opinions.rate(dune, 4)
        settle()
        val waiting = database.settings().all().first().single { it.value == "$dune" }
        assertThat(waiting.name).startsWith(Choices.OnThisPhone)
    }

    private companion object {
        const val WeekSeconds = 604_800L
    }
}
