package org.bookduet.screen.connect

import android.Manifest
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Outside
import org.bookduet.nav.To
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.ui.GoRow
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.Segments
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton

@Composable
internal fun SignInScreen(model: SignInModel, source: String?, go: Go) {
    val outside = LocalOutside.current
    val scope = rememberCoroutineScope()
    val form = model.form
    LaunchedEffect(form.done) {
        val done = form.done ?: return@LaunchedEffect
        // Back past the form, and past the choice of what to add.
        go.back()
        if (source == null) go.instead(To.Source(done))
    }
    val actions = object : FormActions {
        override fun change(new: (Form) -> Form) = model.change(new)

        override fun choose(kind: SourceKind) = model.choose(kind)

        override fun signIn() = asked(model::signIn)

        override fun browse() = asked { model.browse(outside::open) }

        override fun details() = go.to(To.ConnectionDetails(form.kind.id, source))

        override fun addAs(kind: SourceKind) {
            model.carry()
            go.instead(To.SignIn(kind.id))
        }

        override fun trust(problem: SourceProblem.Untrusted) {
            model.trust(problem)
        }

        override fun withoutEncryption(problem: SourceProblem.NotEncrypted) {
            model.change { it.copy(address = "${problem.address}") }
            signIn()
        }

        private fun asked(then: () -> Unit) {
            scope.launch {
                if (model.isAtHome) outside.allowHome()
                then()
            }
        }
    }
    SignInScreen(form, model.kinds, actions, go::back)
}

/** From Android 17 on the reader is asked before an app may look for a server at home. */
private suspend fun Outside.allowHome() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) allow(Manifest.permission.ACCESS_LOCAL_NETWORK)
}

@Composable
internal fun SignInScreen(form: Form, kinds: Set<SourceKind>, actions: FormActions, onBack: () -> Unit) {
    val asks = form.kind.signIn!!
    val stuck = form.problem != null || form.noBrowser
    Page(if (stuck) "I6" else form.kind.drawing(), nameOf(form.tabs), onBack) {
        if (form.problem != null) item { Problem(form.problem, form.kind, form.way, kinds, actions) }
        if (form.noBrowser) {
            item { Problem(stringResource(R.string.no_browser_here), stringResource(R.string.no_browser_text)) }
        }
        if (form.tabs.size > 1) {
            item { Segments(form.tabs, form.kind, { stringResource(it.shown.name) }, actions::choose) }
        }
        item { Address(form, asks, actions) }
        if (asks.ways.size > 2) {
            item {
                Segments(asks.ways, form.way, { stringResource(it.title()) }, { way ->
                    if (way == Way.Browser) actions.browse() else actions.change { it.copy(way = way, problem = null) }
                })
            }
        }
        item { Login(form, asks, actions) }
        asks.note?.let { item { Note(stringResource(it)) } }
        item { Buttons(form, asks, actions) }
        item { GoRow(stringResource(R.string.connection_details), actions::details) }
    }
}

private fun Way.title() = when (this) {
    Way.Password -> R.string.password
    Way.Browser -> R.string.browser
    Way.ApiKey -> R.string.api_key
}

@Composable
private fun Address(form: Form, asks: SourceKind.SignIn, actions: FormActions) = Column {
    Line(
        stringResource(asks.address),
        form.address,
        { typed -> actions.change { it.copy(address = typed) } },
        example = asks.example,
        keyboard = KeyboardType.Uri
    )
    AddressParts.of(form.address)?.Rows()
    if (asks.askName) Line(
        stringResource(R.string.name),
        form.name,
        { typed -> actions.change { it.copy(name = typed) } }
    )
}

@Composable
private fun Login(form: Form, asks: SourceKind.SignIn, actions: FormActions) = Column {
    if (form.way == Way.ApiKey) {
        SecretLine(stringResource(R.string.api_key), form.key, fills = null)
    } else if (form.way == Way.Password || asks.ways.size == 2) {
        asks.user?.let { label ->
            Line(
                stringResource(label),
                form.user,
                { typed -> actions.change { it.copy(user = typed) } },
                keyboard = KeyboardType.Email,
                fills = ContentType.Username
            )
        }
        SecretLine(stringResource(R.string.password), form.password, about = stringResource(R.string.password_hint))
    }
}

@Composable
private fun Buttons(form: Form, asks: SourceKind.SignIn, actions: FormActions) =
    Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        val title = stringResource(if (form.trying) R.string.trying else asks.action)
        MainButton(title, {
            // The segments say how; without them the other way is a button of its own.
            if (form.way == Way.Browser && asks.ways.size == 2) actions.change { it.copy(way = Way.Password) }
            if (form.way == Way.Browser && asks.ways.size > 2) actions.browse() else actions.signIn()
        }, enabled = !form.trying)
        if (asks.ways.size == 2) OtherWay(form, asks, actions)
    }

@Composable
private fun OtherWay(form: Form, asks: SourceKind.SignIn, actions: FormActions) {
    val enabled = !form.trying
    when {
        Way.Browser in asks.ways -> SoftButton(stringResource(R.string.use_browser), actions::browse, enabled = enabled)
        form.way == Way.Password -> SoftButton(stringResource(R.string.use_api_key), {
            actions.change { it.copy(way = Way.ApiKey, problem = null) }
        }, enabled = enabled)
        else -> SoftButton(stringResource(R.string.use_password), {
            actions.change { it.copy(way = Way.Password, problem = null) }
        }, enabled = enabled)
    }
}
