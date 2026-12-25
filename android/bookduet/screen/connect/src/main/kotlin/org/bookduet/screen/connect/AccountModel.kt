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
import org.bookduet.server.SourceChange
import org.bookduet.sources.SourceProblem

internal data class AccountView(
    @StringRes val name: Int,
    val step: Step = Step.Asking,
    /** Whether our server is there, which reads the scores. */
    val server: Boolean = false,
    val scores: Boolean = true,
    val shelves: Boolean = true,
    val rate: Boolean = false
) {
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
    /** The app's: shelves that are on their way are brought to the end. */
    private val scope: CoroutineScope
) : ViewModel(), AccountActions {
    private val format = formats.first { it.account != null }
    private val account = checkNotNull(format.account)
    private val sending = SendsRatings.wanted(format)

    private data class Wanted(val scores: Boolean = true, val shelves: Boolean = true)

    private val step = MutableStateFlow<AccountView.Step>(AccountView.Step.Asking)
    private val wanted = MutableStateFlow(Wanted())
    private var signingIn: Job? = null

    internal val view = combine(step, wanted, sources.now, settings.of(sending)) { step, wanted, server, rate ->
        val there = (server as? ServerSources.View.Known)?.all?.find { it.id == format.id }
        val scores = if (step is AccountView.Step.SignedIn) there?.works == true
        else wanted.scores
        AccountView(format.name, step, there != null, scores, wanted.shelves, rate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), AccountView(format.name))

    private val imports = Channel<Long>(Channel.CONFLATED)

    /** An import to look through. */
    internal val brought: Flow<Long> = imports.receiveAsFlow()

    private val refusals = Channel<Unit>(Channel.CONFLATED)

    /** Our server didn't take the key. */
    internal val refused: Flow<Unit> = refusals.receiveAsFlow()

    init {
        viewModelScope.launch {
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
                val toRate = settings.of(sending).first()
                val code = account.signIn.begin(toRate)
                step.value = AccountView.Step.Waiting(code)
                val tokens = account.signIn.finish(code)
                if (tokens != null) login.keep(account, tokens, toRate)
                if (tokens == null) AccountView.Step.Failed(null) else AccountView.Step.SignedIn()
            } catch (problem: SourceProblem) {
                AccountView.Step.Failed(problem)
            }
            if (step.value is AccountView.Step.SignedIn) {
                tellServer(wanted.value.scores)
                if (wanted.value.shelves) bring()
            }
        }
    }

    /** Before signing in it is a wish; the server has the key only while its scores are used. */
    override fun scores(on: Boolean) {
        wanted.value = wanted.value.copy(scores = on)
        if (step.value is AccountView.Step.SignedIn) viewModelScope.launch { tellServer(on) }
    }

    private suspend fun tellServer(scores: Boolean) {
        val server = sources.now.first { it != ServerSources.View.Asking }
        if (server !is ServerSources.View.Known || server.all.none { it.id == format.id }) return
        val taken = try {
            sources.change(format.id, SourceChange(on = scores, token = if (scores) login.token(account) else ""))
        } catch (_: SourceProblem) {
            false
        }
        if (!taken) refusals.send(Unit)
    }

    override fun shelves(on: Boolean) {
        wanted.value = wanted.value.copy(shelves = on)
    }

    /** Writing there is asked for only by who wants it, so it takes signing in anew. */
    override fun rate(on: Boolean) {
        viewModelScope.launch {
            settings.set(sending, on)
            val now = login.of(account)
            if (if (now == null) signingIn != null else on && !now.toRate) begin()
        }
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
        viewModelScope.launch {
            login.leave(account)
            if (view.value.server) sources.change(format.id, SourceChange(token = ""))
            begin()
        }
    }
}
