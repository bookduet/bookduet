package org.bookduet.screen.connect

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.bookduet.sources.ByBrowser
import org.bookduet.sources.Certificates
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Answers
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.sources.addressesOf
import org.bookduet.sources.isHome
import org.bookduet.store.Connected

/** What is typed into the form of a server, and how the last try went. */
internal data class Form(
    val kind: SourceKind,
    /** The kinds that share this form. */
    val tabs: List<SourceKind>,
    val way: Way,
    val address: String = "",
    val name: String = "",
    val user: String = "",
    val password: TextFieldState = TextFieldState(),
    val key: TextFieldState = TextFieldState(),
    val trying: Boolean = false,
    val problem: SourceProblem? = null,
    val noBrowser: Boolean = false,
    /** The source as it is, when it is being changed. */
    val before: Connected? = null,
    /** Set once it is connected. */
    val done: String? = null
)

@AssistedInject
class SignInModel(
    @Assisted kind: String,
    @Assisted private val source: String?,
    private val sources: Sources,
    private val byBrowser: ByBrowser,
    private val drafts: Drafts
) : ViewModel() {

    @AssistedFactory
    fun interface Factory {
        fun create(@Assisted kind: String, @Assisted source: String?): SignInModel
    }

    internal val kinds get() = sources.kinds

    internal var form by mutableStateOf(
        sources.kind(kind).let { kind ->
            val tabs = servers(sources.kinds).first { kind in it }
            Form(kind, tabs, kind.signIn!!.ways.first(), drafts.address.orEmpty()).also { drafts.address = null }
        }
    )
        private set

    init {
        if (source != null) {
            viewModelScope.launch {
                val before = sources.connected.first().find { it.id == source } ?: return@launch
                val address = form.address.ifEmpty { before.address.orEmpty() }
                form = form.copy(address = address, name = before.name, user = before.user.orEmpty(), before = before)
            }
        }
        // The reader may come back from the browser to an app that Android had closed meanwhile.
        viewModelScope.launch {
            byBrowser.back.filterNotNull().collect { back ->
                snapshotFlow { form.trying }.first { !it }
                attempt { byBrowser.finish(back).id }
            }
        }
    }

    internal fun change(new: (Form) -> Form) {
        form = new(form)
    }

    internal fun choose(kind: SourceKind) = change {
        it.copy(kind = kind, way = kind.signIn!!.ways.first(), problem = null)
    }

    /** The addresses on the reader's own network, which Android asks a permission for. */
    internal val isAtHome get() = addressesOf(form.address).any { isHome(it.host) }

    internal fun signIn() = attempt {
        val answers = answers()
        if (answers.way == Way.ApiKey && !answers.apiKey.orEmpty().fitsHeader()) throw SourceProblem.WrongLogin()
        sources.connect(form.kind.id, answers, source).id
    }

    /** [open] shows a page in the browser, and says whether there is one. */
    internal fun browse(open: (String) -> Boolean) {
        change { it.copy(way = Way.Browser) }
        attempt(over = false) {
            val opened = open(byBrowser.start(form.kind.id, answers(), source))
            change { it.copy(noBrowser = !opened) }
            null
        }
    }

    internal fun trust(problem: SourceProblem.Untrusted) = viewModelScope.launch {
        drafts.details(source).update { it.copy(certificate = Certificates.text(problem.certificate)) }
        if (form.way != Way.Browser) signIn() else change { it.copy(problem = null) }
    }

    internal fun carry() {
        drafts.address = form.address
    }

    private suspend fun answers() = with(form) {
        Answers(
            way,
            address,
            name,
            user.trim(),
            password.text.toString(),
            key.text.toString().trim(),
            details = drafts.details(source).value
        )
    }

    private fun attempt(over: Boolean = true, connect: suspend () -> String?) {
        if (form.trying) return
        form = form.copy(trying = true, problem = null, noBrowser = false)
        viewModelScope.launch {
            form = try {
                val done = connect()
                if (over) drafts.forget(source)
                form.copy(trying = false, done = done)
            } catch (problem: SourceProblem) {
                form.copy(trying = false, problem = problem)
            }
        }
    }

    override fun onCleared() = drafts.forget(source)
}
