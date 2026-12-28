package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.bookduet.library.history.HistoryProblem
import org.bookduet.nav.To
import org.bookduet.screen.connect.AccountView.Step
import org.bookduet.screen.connect.AccountView.Use
import org.bookduet.sources.SourceProblem
import org.bookduet.ui.Card
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.SwitchRow

@Composable
internal fun AccountScreen(
    view: AccountView,
    actions: AccountActions,
    open: (String) -> Unit,
    go: (To) -> Unit,
    onBack: () -> Unit
) = Page("I7", stringResource(view.name), onBack) {
    item { Note(stringResource(R.string.account_about)) }
    when (val step = view.step) {
        Step.Unknown -> item {
            Problem(
                stringResource(R.string.app_unknown, stringResource(view.name)),
                stringResource(R.string.app_unknown_text)
            )
        }
        is Step.SignedIn -> signedIn(view, step, actions, go)
        else -> {
            item { SignInHere(view, step, actions, open) }
            item { Heading(stringResource(R.string.afterwards)) }
            item { Scores(view, actions, go) }
            item {
                SwitchRow(
                    stringResource(R.string.bring_shelves),
                    view.shelves,
                    actions::shelves,
                    text = stringResource(R.string.you_choose)
                )
                SwitchRow(stringResource(R.string.send_ratings), view.rate, actions::rate)
            }
        }
    }
}

@Composable
private fun SignInHere(view: AccountView, step: Step, actions: AccountActions, open: (String) -> Unit) = Column {
    val code = (step as? Step.Waiting)?.code
    if (step is Step.Failed) {
        Failed(stringResource(view.name), step.problem, actions::begin)
        return@Column
    }
    Column(Modifier.padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(16.dp)) {
        MainButton(
            stringResource(R.string.sign_in_browser),
            { if (code != null) open(code.full) },
            enabled = code != null,
            icon = UiR.drawable.ic_globe
        )
        if (code != null) {
            Card {
                Column(
                    Modifier.padding(16.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.on_another_screen), style = MaterialTheme.typography.titleSmall)
                    SoftText(
                        stringResource(R.string.open_and_type, code.page.substringAfter("://")),
                        textAlign = TextAlign.Center
                    )
                    Text(code.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
}

private fun LazyListScope.signedIn(view: AccountView, step: Step.SignedIn, actions: AccountActions, go: (To) -> Unit) {
    item { PlainRow(stringResource(R.string.signed_in), icon = UiR.drawable.ic_check) }
    item { Scores(view, actions, go) }
    item {
        GoRow(
            stringResource(R.string.bring_shelves),
            actions::bring,
            text = stringResource(R.string.you_choose)
        )
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            if (step.busy) {
                LinearProgressIndicator(Modifier.padding(horizontal = Side))
                Note(stringResource(R.string.bringing_shelves))
            } else if (step.problem != null) {
                Failed(stringResource(view.name), step.problem, actions::bring)
            }
        }
        SwitchRow(stringResource(R.string.send_ratings), view.rate, actions::rate)
        LinkText(stringResource(R.string.sign_out), actions::leave, Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun Scores(view: AccountView, actions: AccountActions, go: (To) -> Unit) =
    when (view.use) {
        Use.Possible -> SwitchRow(stringResource(R.string.use_scores), view.scores, actions::scores)
        Use.RatingsOff -> GoRow(
            stringResource(R.string.use_scores),
            { go(To.RatingSources) },
            text = stringResource(R.string.ratings_are_off)
        )
        Use.ServerSilent -> NoScores(stringResource(R.string.server_silent))
        Use.ServerCant -> NoScores(stringResource(R.string.server_cant_score, stringResource(view.name)))
        Use.Unknown -> NoScores(null)
    }

@Composable
private fun NoScores(why: String?) = PlainRow(stringResource(R.string.use_scores), text = why, enabled = false)

/** [problem] is null for a code that got too old. */
@Composable
private fun Failed(name: String, problem: Exception?, onAgain: () -> Unit) {
    val (title, text) = when (problem) {
        null -> stringResource(R.string.code_old) to stringResource(R.string.code_old_text)
        is SourceProblem.WrongLogin ->
            stringResource(R.string.not_let_in) to stringResource(R.string.not_let_in_text, name)
        is SourceProblem.Unreachable ->
            stringResource(R.string.site_away, name) to stringResource(R.string.site_away_text)
        is HistoryProblem.Empty -> stringResource(R.string.shelves_empty) to stringResource(R.string.shelves_empty_text)
        else -> stringResource(R.string.site_broken, name) to stringResource(R.string.site_broken_text)
    }
    val action = if (problem == null) R.string.code_new else R.string.try_again
    Problem(title, text, action = stringResource(action), onAction = onAgain)
}
