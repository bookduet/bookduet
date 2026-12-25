package org.bookduet.screen.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Way
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.fingerprint
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton

/** Why it didn't connect and what to do about it, above the form. */
@Composable
internal fun Problem(
    problem: SourceProblem,
    kind: SourceKind,
    way: Way,
    kinds: Set<SourceKind>,
    actions: ProblemActions
) {
    val name = stringResource(kind.shown.name)
    when (problem) {
        is SourceProblem.OtherServer -> OtherKind(name, kinds.find { it.id == problem.kind }, actions::addAs)
        is SourceProblem.Unreachable -> Problem(
            stringResource(R.string.no_answer),
            stringResource(R.string.no_answer_text, problem.host, problem.port ?: 0)
        )
        is SourceProblem.WrongLogin -> WrongLogin(way)
        is SourceProblem.NoPage -> Problem(stringResource(R.string.no_page), stringResource(R.string.no_page_text))
        is SourceProblem.Untrusted -> Problem(
            stringResource(R.string.untrusted),
            stringResource(R.string.untrusted_text),
            code = problem.certificate.fingerprint,
            action = stringResource(R.string.untrusted_action)
        ) { actions.trust(problem) }
        is SourceProblem.NotEncrypted -> Problem(
            stringResource(R.string.unencrypted),
            stringResource(R.string.unencrypted_text),
            action = stringResource(R.string.unencrypted_action)
        ) { actions.withoutEncryption(problem) }
        is SourceProblem.NotAnAddress -> Problem(
            stringResource(R.string.no_address),
            stringResource(R.string.no_address_text, kind.signIn?.example.orEmpty())
        )
        else -> Problem(stringResource(R.string.broken), stringResource(R.string.broken_text))
    }
}

@Composable
private fun WrongLogin(way: Way) = when (way) {
    Way.Password -> Problem(stringResource(R.string.wrong_login), stringResource(R.string.wrong_login_text))
    Way.ApiKey -> Problem(stringResource(R.string.wrong_key), stringResource(R.string.wrong_key_text))
    Way.Browser -> Problem(stringResource(R.string.browser_failed), stringResource(R.string.browser_failed_text))
}

/** [other] is null when no kind knows it. */
@Composable
private fun OtherKind(name: String, other: SourceKind?, onAdd: (SourceKind) -> Unit) {
    if (other == null) {
        return Problem(stringResource(R.string.other_unknown, name), stringResource(R.string.other_unknown_text))
    }
    val add = { onAdd(other) }
    val text = stringResource(R.string.other_known_text, name)
    // A kind whose form asks for a name is no server with a name of its own.
    if (other.signIn?.askName == true) {
        Problem(
            stringResource(R.string.other_catalogue),
            text,
            action = stringResource(R.string.other_catalogue_action),
            onAction = add
        )
    } else {
        val its = stringResource(other.shown.name)
        Problem(
            stringResource(R.string.other_known, its),
            text,
            action = stringResource(R.string.other_known_action, its),
            onAction = add
        )
    }
}

/** Red, and said aloud by a screen reader as soon as it appears. */
@Composable
internal fun Problem(
    title: String,
    text: String,
    code: String? = null,
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        MaterialTheme.shapes.medium,
        MaterialTheme.colorScheme.errorContainer
    ) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (code != null) {
                Text(code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
            if (action != null) SoftButton(action, onAction)
        }
    }
}
