package org.bookduet.screen.connect

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.bookduet.sources.Libraries.Library
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.TickRow
import org.bookduet.ui.booksText

@Composable
internal fun LibrariesScreen(model: LibrariesModel, onBack: () -> Unit) =
    LibrariesScreen(model.libraries, model.problem, model::show, model::load, onBack) {
        model.keep()
        onBack()
    }

@Composable
internal fun LibrariesScreen(
    libraries: List<Library>,
    problem: Trouble?,
    onShow: (Library, Boolean) -> Unit,
    onAgain: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    Page("I16", stringResource(R.string.libraries_to_show), onBack, bottom = {
        // Hiding all of them is removing the source, which has a button of its own.
        MainButton(stringResource(R.string.done), onDone, enabled = libraries.any { it.shown })
    }) {
        if (problem != null) {
            item {
                Problem(
                    stringResource(R.string.no_answer),
                    stringResource(problem.text),
                    action = stringResource(R.string.try_again),
                    onAction = onAgain
                )
            }
        }
        items(libraries.size) { index ->
            val library = libraries[index]
            TickRow(library.name, library.shown, { onShow(library, it) }, text = booksText(library.books))
        }
        if (libraries.isNotEmpty()) item { Note(stringResource(R.string.libraries_note)) }
    }
}
