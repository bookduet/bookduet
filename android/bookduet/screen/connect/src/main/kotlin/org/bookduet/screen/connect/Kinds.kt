package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Way

/** The kinds of server, in the order of the drawings. Those that share a form are together. */
internal fun servers(kinds: Set<SourceKind>): List<List<SourceKind>> =
    kinds.filter { it.shown.group == SourceKind.Group.Server && it.signIn != null }.sortedBy { it.shown.place }
        .groupBy { it.signIn?.together ?: it.id }.values.toList()

@Composable
internal fun nameOf(kinds: List<SourceKind>): String {
    val names = kinds.map { stringResource(it.shown.name) }
    return names.reduce { all, next -> stringResource(R.string.one_or_other, all, next) }
}

/** The drawing its form looks like. */
internal fun SourceKind.drawing(): String = signIn?.run {
    when {
        together != null -> "I14"
        askName -> "I13"
        Way.entries.all { it in ways } -> "I5"
        optional -> "I4"
        else -> "I3"
    }
}.orEmpty()
