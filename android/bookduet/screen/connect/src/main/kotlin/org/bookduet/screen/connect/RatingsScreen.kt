package org.bookduet.screen.connect

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.bookduet.nav.To
import org.bookduet.ratings.PhoneSites
import org.bookduet.server.InfoSource
import org.bookduet.server.Library
import org.bookduet.server.SourceChange
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.SheetContent
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow
import org.bookduet.ui.numberText

/** [accounts] are the sites with a screen of their own to sign in on, and whether that is possible. */
@Composable
internal fun RatingsScreen(
    view: RatingSources.View,
    accounts: Map<String, Boolean>,
    actions: RatingsActions,
    go: (To) -> Unit,
    onBack: () -> Unit
) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    fun turn(source: InfoSource, on: Boolean) =
        if (on && source.asksFirst) asked = source.id else actions.turn(source.id, SourceChange(on))
    val alone = view.server == ServerSources.View.NoServer
    val all = (view.server as? ServerSources.View.Known)?.all.orEmpty().filter { it.kind == InfoSource.Kind.Ratings }
    Page(if (alone) "I18" else "I8", stringResource(R.string.ratings), onBack) {
        item { SwitchRow(stringResource(R.string.show_ratings), view.shown, actions::show) }
        if (view.shown) {
            if (alone) phoneAsks(view.phone, accounts, actions, go)
            else serverAsks(view.server, all, actions::again) { source ->
                if (source.needsLogin && !source.signedIn && source.id in accounts) {
                    SignInRow(source.name, accounts[source.id] == true, go)
                } else {
                    RatingsRow(source, ::turn)
                }
            }
            view.library?.takeIf { !alone && it.all > 0 }?.let { library ->
                item {
                    Heading(stringResource(R.string.your_library))
                    RateLibrary(library, actions::rateLibrary)
                }
            }
        }
    }
    all.find { it.id == asked }?.let { source ->
        TurnOnSheet(source, { actions.turn(source.id, it) }, onClose = { asked = null })
    }
}

private fun LazyListScope.phoneAsks(
    sites: List<PhoneSites.Turned>,
    accounts: Map<String, Boolean>,
    actions: RatingsActions,
    go: (To) -> Unit
) {
    item { Heading(stringResource(R.string.phone_asks)) }
    items(sites.size, key = { sites[it].site.id }) { index ->
        val (site, isOn, isReady) = sites[index]
        if (isReady) SwitchRow(site.name, isOn, { actions.turnHere(site.id, it) }, text = stringResource(site.about))
        else SignInRow(site.name, accounts[site.id] == true, go)
    }
    item {
        Heading(stringResource(R.string.only_server_asks))
        val more = Modifier.clickable(role = Role.Button) { go(To.WhatServerAdds) }
        PlainRow(stringResource(R.string.only_server_sites), more, icon = UiR.drawable.ic_lock)
        GoRow(stringResource(R.string.server_adds), { go(To.WhatServerAdds) }, icon = UiR.drawable.ic_info)
        Note(stringResource(R.string.phone_asks_note))
    }
}

private fun LazyListScope.serverAsks(
    server: ServerSources.View,
    sites: List<InfoSource>,
    onAgain: () -> Unit,
    row: @Composable (InfoSource) -> Unit
) {
    val (theirs, ours) = sites.partition { it.unofficial }
    if (server is ServerSources.View.Known) item { Heading(stringResource(R.string.server_asks)) }
    if (server == ServerSources.View.NoAnswer) item { NoAnswer(onAgain) }
    items(ours.size, key = { ours[it].id }) { row(ours[it]) }
    if (theirs.isNotEmpty()) item { Heading(stringResource(R.string.off_until)) }
    items(theirs.size, key = { theirs[it].id }) { row(theirs[it]) }
}

@Composable
internal fun RateLibrary(library: Library, onRate: (Boolean) -> Unit) =
    SwitchRow(stringResource(R.string.rate_every_book), library.on, onRate, text = progressOf(library))

/** "40,000 of 155,212, about 6 days left" */
@Composable
private fun progressOf(library: Library): String = with(library) {
    if (done >= all) return stringResource(R.string.library_done, numberText(all))
    val part = stringResource(R.string.library_part, numberText(done), numberText(all))
    if (on) pluralStringResource(R.plurals.library_left, daysLeft, part, numberText(daysLeft)) else part
}

/** Whether there is something to say, or a key to ask for, before it is turned on. */
private val InfoSource.asksFirst get() = unofficial || needsLogin && !signedIn

/** A site that answers only who has an account there. Grey when nobody can sign in there from this copy of the app. */
@Composable
private fun SignInRow(name: String, isPossible: Boolean, go: (To) -> Unit) {
    if (!isPossible) return PlainRow(name, text = stringResource(R.string.cant_sign_in_yet), enabled = false)
    PlainRow(
        name,
        Modifier.clickable(role = Role.Button) { go(To.Hardcover) },
        stringResource(R.string.free_account)
    ) {
        Text(
            stringResource(R.string.sign_in),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun RatingsRow(source: InfoSource, onTurn: (InfoSource, Boolean) -> Unit) {
    val text = when {
        source.needsLogin -> if (source.signedIn) R.string.signed_in else R.string.needs_login
        source.reactionsOnly -> R.string.reactions_only
        source.unofficial && source.on -> if (source.lists) R.string.books_in_lists else R.string.books_i_open
        source.narration -> R.string.rates_narration
        else -> null
    }
    SwitchRow(source.name, source.works, { onTurn(source, it) }, text = text?.let { stringResource(it) })
}

/** What turning [source] on means, before it is. One that needs the reader's own key asks for it here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TurnOnSheet(source: InfoSource, onTurnOn: (SourceChange) -> Unit, onClose: () -> Unit) =
    // Opened half way, a small screen would hide the second answer.
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        TurnOn(source, onTurnOn, onClose)
    }

@Composable
internal fun TurnOn(source: InfoSource, onTurnOn: (SourceChange) -> Unit, onClose: () -> Unit) {
    val key = rememberTextFieldState()
    val needsKey = source.needsLogin && !source.signedIn
    var inLists by rememberSaveable { mutableStateOf(source.lists) }
    // Of one without a score there is nothing to show in a list.
    val asksHowMuch = source.unofficial && !source.reactionsOnly
    SheetContent("I9", stringResource(R.string.turn_on_which, source.name)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = Side), Arrangement.spacedBy(8.dp)) {
                if (source.unofficial) SoftText(stringResource(R.string.unofficial, source.name))
                if (needsKey) SoftText(stringResource(R.string.key_needed, source.name))
            }
            if (asksHowMuch) {
                RadioRow(
                    stringResource(R.string.books_i_open),
                    !inLists,
                    { inLists = false },
                    text = stringResource(R.string.books_i_open_text)
                )
                RadioRow(
                    stringResource(R.string.books_in_lists),
                    inLists,
                    { inLists = true },
                    text = stringResource(R.string.books_in_lists_text)
                )
            }
            if (needsKey) SecretLine(stringResource(R.string.api_key), key)
            Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                MainButton(stringResource(R.string.turn_on), {
                    val token = key.text.toString().trim().ifEmpty { null }
                    onTurnOn(SourceChange(on = true, token = token, lists = inLists.takeIf { asksHowMuch }))
                    onClose()
                }, enabled = !needsKey || key.text.isNotBlank())
                SoftButton(stringResource(R.string.leave_off), onClose)
            }
        }
    }
}
