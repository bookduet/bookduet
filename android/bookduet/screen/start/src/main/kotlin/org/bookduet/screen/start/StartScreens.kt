package org.bookduet.screen.start

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.nav.BookRef
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.store.Connections
import org.bookduet.store.Other
import org.bookduet.store.Others
import org.bookduet.store.Refused
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** Whether the start was shown. The app opens with [To.Start] until it was. */
val Started = choice("started", false)

@ContributesIntoSet(AppScope::class)
@Inject
class StartScreens(
    private val folders: PhoneFolders,
    private val connections: Connections,
    private val others: Others,
    private val settings: Settings
) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.Start> {
            LaunchedEffect(Unit) { settings.set(Started, true) }
            StartScreen(go::to)
        }
        phoneFolders(go)
        entry<To.UnreadableFiles> {
            val files by connections.refused().collectAsStateWithLifecycle(null)
            UnreadableFilesScreen(files, { go.to(To.ProtectedFile(it.source, it.key)) }, go::back)
        }
        entry<To.ProtectedFile> { place ->
            val outside = LocalOutside.current
            val scope = rememberCoroutineScope()
            val files by connections.refused().collectAsStateWithLifecycle(null)
            val file = files?.find { it.source == place.source && it.key == place.key }
            if (file != null) {
                ProtectedFileScreen(file, outside::open, {
                    scope.launch { go.to(To.Book(BookRef.Elsewhere(others.remember(file.wanted())))) }
                }, go::back)
            } else if (files != null) {
                // It was replaced or deleted meanwhile.
                LaunchedEffect(Unit) { go.back() }
            }
        }
    }

    private fun EntryProviderScope<To>.phoneFolders(go: Go) = entry<To.PhoneFolders> {
        val outside = LocalOutside.current
        val messages = LocalMessages.current
        val resources = LocalResources.current
        val undo = stringResource(UiR.string.undo)
        val scope = rememberCoroutineScope()
        val found by folders.found.collectAsStateWithLifecycle(null)
        PhoneFoldersScreen(
            found,
            FolderActions(
                add = { scope.launch { outside.folder()?.let(folders::add) } },
                look = { folders.look() },
                remove = { folder ->
                    folders.remove(folder)
                    val removed = resources.getString(R.string.folder_removed, folder.name)
                    messages.undoable(removed, undo) { folders.add(folder.address) }
                },
                unreadable = { go.to(To.UnreadableFiles) },
                done = { go.to(To.Home) }
            ),
            go::back
        )
    }
}

/** The book in a file that can't be opened, to look for it in shops and free libraries. */
private fun Refused.wanted() =
    Other(key = "$source/$key", title = title ?: name.substringBeforeLast('.'), author = author.orEmpty())
