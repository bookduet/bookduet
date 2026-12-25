package org.bookduet.screen.taste

import android.content.Context
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.bookduet.library.history.Came
import org.bookduet.library.history.Histories
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.SourceHistory
import org.bookduet.nav.PickedFile
import org.bookduet.nav.To
import org.bookduet.store.ImportRow
import org.bookduet.store.PastBooks
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.Page
import org.bookduet.ui.R as UiR

/** What was brought before, and the sources a history can come from. */
data class BringShown(val before: List<ImportRow> = emptyList(), val sources: List<String> = emptyList())

@Inject
class BringModel(
    private val histories: Histories,
    private val sources: SourceHistory,
    books: PastBooks,
    private val context: Context,
    app: CoroutineScope
) : Working(app) {

    val shown: StateFlow<BringShown> = combine(books.imports(), sources.names) { before, names ->
        BringShown(before.filter { it.books > 0 }, names)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), BringShown())

    /** Reads what the reader picked. Every format looks at it, whichever row they tapped. */
    fun open(file: PickedFile, go: (To) -> Unit) = start({ histories.open(contentOf(file)) }) { came ->
        when (came) {
            is Came.Books -> go(To.WhatCounts(came.imports.first()))
            is Came.Table -> go(To.Columns(came.import))
        }
    }

    fun fromSources(go: (To) -> Unit) = start(sources::bring) { go(To.WhatCounts(it)) }

    private fun contentOf(file: PickedFile) = HistoryFile(file.name) {
        try {
            context.contentResolver.openInputStream(file.address.toUri()) ?: throw FileNotFoundException()
        } catch (problem: SecurityException) {
            // The app that has the file took it back.
            throw IOException(problem)
        }
    }
}

/** What one can do on G2. */
interface BringActions {
    fun to(place: To)
    fun pickFile()
    fun fromSources()
    fun back()
}

@Composable
fun BringScreen(shown: BringShown, work: Work, does: BringActions) {
    Page(
        "G2",
        stringResource(R.string.taste_bring),
        does::back,
        bottom = if (work ==
            Work()
        ) null else { -> WorkNote(work) }
    ) {
        item {
            GoRow(
                stringResource(R.string.bring_amazon),
                { does.to(To.KindleHistory) },
                text = stringResource(R.string.bring_amazon_text),
                icon = UiR.drawable.ic_book
            )
            GoRow(
                stringResource(R.string.bring_reviews),
                does::pickFile,
                text = stringResource(R.string.bring_reviews_text),
                icon = UiR.drawable.ic_file
            )
            GoRow(
                stringResource(R.string.bring_profile),
                { does.to(To.PublicProfile) },
                text = stringResource(R.string.bring_profile_text),
                icon = UiR.drawable.ic_person
            )
            GoRow(
                stringResource(R.string.bring_account),
                { does.to(To.Hardcover) },
                text = stringResource(R.string.bring_account_text),
                icon = UiR.drawable.ic_key
            )
            if (shown.sources.isNotEmpty()) {
                GoRow(
                    stringResource(R.string.bring_sources),
                    does::fromSources,
                    text = shown.sources.joinToString(", "),
                    icon = UiR.drawable.ic_library
                )
            }
            GoRow(
                stringResource(R.string.bring_file),
                does::pickFile,
                text = stringResource(R.string.bring_file_text),
                icon = UiR.drawable.ic_folder
            )
            GoRow(
                stringResource(R.string.bring_none),
                { does.to(To.LikedBooks) },
                text = stringResource(R.string.bring_none_text),
                icon = UiR.drawable.ic_star
            )
        }
        if (shown.before.isNotEmpty()) item { Heading(stringResource(R.string.bring_before)) }
        items(shown.before, key = { it.from.id }) { one ->
            val done = one.from.done
            GoRow(
                one.from.from,
                { does.to(if (done) To.ImportDone(one.from.id) else To.WhatCounts(one.from.id)) },
                text = books(one.books).let { if (done) it else stringResource(R.string.bring_unfinished, it) },
                icon = UiR.drawable.ic_import
            )
        }
    }
}
