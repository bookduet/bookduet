package org.bookduet.screen.connect

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import java.time.Clock
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.bookduet.library.Settings
import org.bookduet.library.history.Account
import org.bookduet.library.history.AccountHistory
import org.bookduet.library.history.AccountLogin
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.Histories
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.RatedBook
import org.bookduet.library.history.SendsRatings
import org.bookduet.library.history.SignIn
import org.bookduet.library.history.Tokens
import org.bookduet.ratings.PhoneSites
import org.bookduet.ratings.RatingChoices
import org.bookduet.screen.connect.AccountView.Step
import org.bookduet.screen.connect.AccountView.Use
import org.bookduet.server.Advice
import org.bookduet.server.InfoSource
import org.bookduet.server.InfoSources
import org.bookduet.server.SourceChange
import org.bookduet.server.Told
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Signing in to a service and out of it, with a page that may be left at any time. */
@RunWith(RobolectricTestRunner::class)
class AccountModelTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    private val scope = CoroutineScope(SupervisorJob())
    private val clock = Clock.systemUTC()
    private val settings = Settings(database.settings())
    private var page = ViewModelStore()
    private val pages = mutableListOf<Job>()

    // The test itself keeps the main thread busy.
    @Before
    fun elsewhere() = Dispatchers.setMain(Dispatchers.Default)

    @After
    fun close() {
        page.clear()
        scope.cancel()
        // One that still ends would use the main thread while it is put back.
        runBlocking { pages.joinAll() }
        database.close()
        Dispatchers.resetMain()
    }

    private object Service : HistoryFormat, Account, SignIn {
        override val id = "a"
        override val name = 0
        override val account = this
        override val secrets = id
        override val signIn = this
        override val possible = true
        lateinit var letIn: CompletableDeferred<Tokens?>
        lateinit var revoked: CompletableDeferred<Unit>

        override suspend fun begin(toRate: Boolean) = SignIn.Code("$toRate", "", "", "", 1, 1)
        override suspend fun finish(code: SignIn.Code) = letIn.await()
        override suspend fun renew(renew: String) = error("unused")
        override suspend fun leave(renew: String) = revoked.await()
        override suspend fun read(token: String) = emptyList<FoundPast>()
        override suspend fun rate(token: String, book: RatedBook) = true
    }

    private val secrets = object : Secrets {
        @Volatile var kept = emptyMap<String, String>()
        override suspend fun of(source: String) = kept
        override suspend fun keep(source: String, secrets: Map<String, String>) {
            kept = secrets
        }

        override suspend fun forget(source: String) {
            kept = emptyMap()
        }
    }

    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> error("unused") } as T

    private val server = object : Advice by nothing() {
        val told = CopyOnWriteArrayList<SourceChange>()
        @Volatile var isThere = true
        override val there = flowOf(true)
        override fun sources(): Flow<Told<InfoSources>> = flow {
            if (isThere) emit(Told(InfoSources(listOf(InfoSource("a", "A", InfoSource.Kind.Ratings, true))), 0))
        }

        override suspend fun change(source: String, change: SourceChange) = isThere && told.add(change)
    }

    private val formats = setOf(Service)
    private val sites = PhoneSites(emptySet(), database.answers(), settings, clock, server, AlwaysOnline, scope)
    private val login = AccountLogin(secrets, clock)
    private val sources = ServerSources(server, scope)
    private val sending = SendsRatings.wanted(Service)

    @Before
    fun unanswered() {
        Service.letIn = CompletableDeferred()
        Service.revoked = CompletableDeferred()
    }

    /** As the page opens it anew. */
    private fun model(): AccountModel = AccountModel(
        formats,
        login,
        AccountHistory(
            Histories(formats, database.imports(), database.pastBooks(), database.copying(), context, clock),
            login
        ),
        settings,
        sources,
        RatingSources(settings, sources, sites),
        sites,
        SendsRatings(formats, login, settings, database.books(), database.readings(), scope),
        scope
    ).also {
        page.put("a", it)
        pages += it.viewModelScope.coroutineContext.job
    }

    private suspend fun signedIn(toRate: Boolean) = login.keep(Service, Tokens("key", "renew", WeekSeconds), toRate)

    private suspend fun AccountModel.shows(what: (AccountView) -> Boolean): AccountView =
        withTimeout(Patience) { view.first(what) }

    private suspend fun soon(what: suspend () -> Boolean) = withTimeout(Patience) {
        while (!what()) kotlinx.coroutines.delay(5)
    }

    @Test
    fun `ratings are sent only once the reader let the app write there`() = runBlocking<Unit> {
        signedIn(toRate = false)
        val model = model()
        model.shows { it.step is Step.SignedIn }
        model.rate(true)
        val waiting = model.shows { it.step is Step.Waiting }
        assertThat((waiting.step as Step.Waiting).code.text).isEqualTo("true")
        assertThat(waiting.rate).isTrue()
        assertThat(settings.of(sending).first()).isFalse()
        page.clear()
        val again = model()
        assertThat(again.shows { it.step is Step.SignedIn }.rate).isFalse()
        again.rate(true)
        again.shows { it.step is Step.Waiting }
        Service.letIn.complete(Tokens("new", "renew", WeekSeconds))
        assertThat(again.shows { it.step is Step.SignedIn && it.rate }.rate).isTrue()
        assertThat(login.of(Service)?.toRate).isTrue()
        again.rate(false)
        again.shows { !it.rate }
        assertThat(settings.of(sending).first()).isFalse()
    }

    @Test
    fun `signing out reaches our server also when the page is left and the service doesn't answer`() =
        runBlocking<Unit> {
            signedIn(toRate = true)
            settings.set(sending, true)
            val model = model()
            model.shows { it.step is Step.SignedIn && it.use == Use.Possible }
            model.leave()
            page.clear()
            soon { server.told.toList() == listOf(SourceChange(token = "")) }
            soon { login.of(Service) == null && !settings.of(sending).first() }
        }

    @Test
    fun `the reader hears when our server may still have the key`() = runBlocking<Unit> {
        signedIn(toRate = true)
        server.isThere = false
        val model = model()
        model.shows { it.step is Step.SignedIn }
        model.leave()
        assertThat(withTimeout(Patience) { model.refused.first() }).isEqualTo(R.string.server_keeps_key)
        Service.revoked.complete(Unit)
        model.shows { it.step is Step.Waiting && !it.rate }
        soon { login.of(Service) == null }
    }

    @Test
    fun `who wanted no scores isn't taken to want them for signing in again`() = runBlocking<Unit> {
        sites.turn("a", false)
        val model = model()
        model.shows { it.step is Step.Waiting && !it.scores }
        model.rate(true)
        Service.letIn.complete(Tokens("new", "renew", WeekSeconds))
        model.shows { it.step is Step.SignedIn }
        soon { server.told.isNotEmpty() }
        assertThat(server.told.toList()).containsExactly(SourceChange(on = false, token = ""))
        assertThat(sites.isOn("a")).isFalse()
    }

    @Test
    fun `it says why the scores can't be used`() = runBlocking<Unit> {
        signedIn(toRate = false)
        server.isThere = false
        val model = model()
        model.shows { it.use == Use.ServerSilent }
        settings.set(RatingChoices.Shown, RatingChoices.Show.No)
        model.shows { it.use == Use.RatingsOff }
    }

    private companion object {
        const val WeekSeconds = 604_800L
        const val Patience = 5_000L
    }
}
