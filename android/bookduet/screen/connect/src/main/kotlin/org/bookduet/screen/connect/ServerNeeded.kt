package org.bookduet.screen.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.bookduet.nav.To
import org.bookduet.ui.Note
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton

/** In place of what only our server knows: [why] it is needed, and what else it is for. Nothing while it is asked. */
@Composable
internal fun ServerNeeded(view: ServerSources.View, @StringRes why: Int, onAgain: () -> Unit, go: (To) -> Unit) =
    when (view) {
        ServerSources.View.NoServer -> Column {
            Note(stringResource(why))
            SoftButton(
                stringResource(R.string.server_adds),
                { go(To.WhatServerAdds) },
                Modifier.padding(horizontal = Side),
                icon = UiR.drawable.ic_info
            )
        }
        ServerSources.View.NoAnswer -> NoAnswer(onAgain)
        ServerSources.View.Asking, is ServerSources.View.Known -> Unit
    }

@Composable
internal fun NoAnswer(onAgain: () -> Unit) = Problem(
    stringResource(R.string.no_answer),
    stringResource(R.string.problem_no_answer),
    action = stringResource(R.string.try_again),
    onAction = onAgain
)
