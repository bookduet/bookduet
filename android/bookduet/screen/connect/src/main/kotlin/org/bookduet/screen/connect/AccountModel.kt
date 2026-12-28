package org.bookduet.screen.connect

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Settings
import org.bookduet.library.history.AccountHistory
import org.bookduet.library.history.AccountLogin
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.HistoryProblem
import org.bookduet.library.history.SendsRatings
import org.bookduet.library.history.SignIn
import org.bookduet.ratings.PhoneSites
import org.bookduet.screen.connect.AccountView.Use
import org.bookduet.server.SourceChange
import org.bookduet.sources.SourceProblem

internal data class AccountView(
    @StringRes val name: Int,
    val step: Step = Step.Asking,
    val use: Use = Use.Unknown,
    val scores: Boolean = true,
    val shelves: Boolean = true,
    val rate: Boolean = false
) {
    /** Whether somebody can use its scores: our server, or without one the phone. */
    enum class Use { Possible, RatingsOff, ServerSilent, ServerCant, Unknown }

    sealed interface Step {
        data object Asking : Step

        /** Nobody has told the service about this copy of the app. */
        data object Unknown : Step

        /** Waits for the reader to type [code] on the service's page. */
        data class Waiting(val code: SignIn.Code) : Step

        /** Null for a code that got too old. */
        data class Failed(val problem: SourceProblem?) : Step

        data class SignedIn(val busy: Boolean = false, val problem: Exception? = null) : Step
    }
}

/** What one can do about the account, before and after signing in. */
internal interface AccountActions {
    fun begin()
    fun scores(on: Boolean)
    fun shelves(on: Boolean)
    fun rate(on: Boolean)
    fun bring()
    fun leave()
}

/** The one service that has an account: what the reader wants of it, signing in there and what comes of it. */
@Inject
class AccountModel(
    formats: Set<HistoryFormat>,
    private val login: AccountLogin,
    private val history: AccountHistory,
    private val settings: Settings,
    private val sources: ServerSources,
    private val ratings: RatingSources,
    private val phone: PhoneSites,
    private val sends: SendsRatings,
    /** The app's: what is on its way, such as shelves or signing out, is brought to the end. */
    private val scope: CoroutineScope
) : ViewModel(), AccountActions {
    private val format = formats.first { it.account != null }
    private val account = checkNotNull(format.account)
    private val sending = SendsRatings.wanted(format)

    /** Before signing in these are wishes. */
    private data class Wanted(val scores: Boolean = true, val shelves: Boolean = true, val rate: Boolean = false)

    private val step = MutableStateFlow<AccountView.Step>(AccountView.Step.Asking)
    private val wanted = MutableStateFlow(Wanted())
    private var signingIn: Job? = null

    /** Whether the scores can be used, and are, by who uses them now. */
    private val scored = combine(ratings.now, phone.sites) { ratings, phone ->
        val isUsed = when (val server = ratings.server) {
            is ServerSources.View.Known -> server.all.find { it.id == format.id }?.works
            ServerSources.View.NoServer -> phone.find { it.site.id == format.id }?.isOn
            else -> null
        }
        val use = when {
            !ratings.shown -> Use.RatingsOff
            isUsed != null -> Use.Possible
            ratings.server is ServerSources.View.Known -> Use.ServerCant
            ratings.server == ServerSources.View.NoAnswer -> Use.ServerSilent
            else -> Use.Unknown
        }
        use to (isUsed == true)
    }

    internal val view = combine(step, wanted, scored, settings.of(sending)) { step, wanted, scored, sends ->
        val signedIn = step is AccountView.Step.SignedIn
        val (use, isUsed) = scored
        val scores = if (signedIn) isUsed else wanted.scores
        AccountView(format.name, step, use, scores, wanted.shelves, if (signedIn) sends else wanted.rate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), AccountView(format.name))

    private val imports = Channel<Long>(Channel.CONFLATED)

    /** An import to look through. */
    internal val brought: Flow<Long> = imports.receiveAsFlow()

    private val refusals = Channel<Int>(Channel.CONFLATED)

    /** What to say when our server didn't take the key, or may still have it. */
    internal val refused: Flow<Int> = refusals.receiveAsFlow()

    init {
        viewModelScope.launch {
            // Whoever signs in again has said before what they want.
            wanted.value = Wanted(scores = phone.isOn(format.id), rate = settings.of(sending).first())
            if (login.of(account) != null) step.value = AccountView.Step.SignedIn() else begin()
        }
    }

    override fun begin() {
        signingIn?.cancel()
        if (!account.signIn.possible) {
            step.value = AccountView.Step.Unknown
            return
        }
        step.value = AccountView.Step.Asking
        signingIn = viewModelScope.launch {
            step.value = try {
                val toRate = wanted.value.rate
                val code = account.signIn.begin(toRate)
                step.value = AccountView.Step.Waiting(code)
                val tokens = account.signIn.finish(code)
                if (tokens != null) {
                    login.keep(account, tokens, toRate)
                    send(toRate && wanted.value.rate)
                }
                if (tokens == null) AccountView.Step.Failed(null) else AccountView.Step.SignedIn()
            } catch (problem: SourceProblem) {
                AccountView.Step.Failed(problem)
            }
            if (step.value is AccountView.Step.SignedIn) {
                useScores(wanted.value.scores)
                if (wanted.value.shelves) bring()
            }
        }
    }

    /** Before signing in it is a wish; the server has the key only while its scores are used. */
    override fun scores(on: Boolean) {
        wanted.value = wanted.value.copy(scores = on)
        if (step.value is AccountView.Step.SignedIn) viewModelScope.launch { useScores(on) }
    }

    private suspend fun useScores(on: Boolean) {
        phone.turn(format.id, on)
        tellServer(on)
    }

    private suspend fun tellServer(scores: Boolean) {
        val server = sources.now.first { it != ServerSources.View.Asking }
        if (server !is ServerSources.View.Known || server.all.none { it.id == format.id }) return
        val taken = try {
            sources.change(format.id, SourceChange(on = scores, token = if (scores) login.token(account) else ""))
        } catch (_: SourceProblem) {
            false
        }
        if (!taken) refusals.send(R.string.server_refused_key)
    }

    override fun shelves(on: Boolean) {
        wanted.value = wanted.value.copy(shelves = on)
    }

    /** Writing there is asked for only by who wants it, so it takes signing in anew, and is on only after that. */
    override fun rate(on: Boolean) {
        wanted.value = wanted.value.copy(rate = on)
        viewModelScope.launch {
            val now = login.of(account)
            send(wanted.value.rate && now?.toRate == true)
            if (if (now == null) signingIn != null else on && !now.toRate) begin()
        }
    }

    /** What waits is sent, or forgotten. */
    private suspend fun send(on: Boolean) {
        settings.set(sending, on)
        sends.start()
    }

    override fun bring() {
        if ((step.value as? AccountView.Step.SignedIn)?.busy != false) return
        step.value = AccountView.Step.SignedIn(busy = true)
        viewModelScope.launch {
            val problem = scope.async {
                try {
                    imports.send(history.bring(format))
                    null
                } catch (problem: SourceProblem) {
                    problem
                } catch (problem: HistoryProblem) {
                    problem
                }
            }.await()
            step.value = if (problem is SourceProblem.WrongLogin) AccountView.Step.Failed(problem)
            else AccountView.Step.SignedIn(problem = problem)
        }
    }

    override fun leave() {
        step.value = AccountView.Step.Asking
        wanted.value = wanted.value.copy(rate = false)
        // The service may take long to answer, or our server: neither waits for the other.
        scope.launch { if (!takeFromServer()) refusals.send(R.string.server_keeps_key) }
        val left = scope.async {
            send(false)
            login.leave(account)
        }
        viewModelScope.launch {
            left.await()
            begin()
        }
    }

    /** False when our server may still have the key. */
    private suspend fun takeFromServer(): Boolean =
        when (val server = sources.now.first { it != ServerSources.View.Asking }) {
            is ServerSources.View.Known ->
                server.all.none { it.id == format.id } || sources.change(format.id, SourceChange(token = ""))
            else -> server is ServerSources.View.NoServer
        }
}
