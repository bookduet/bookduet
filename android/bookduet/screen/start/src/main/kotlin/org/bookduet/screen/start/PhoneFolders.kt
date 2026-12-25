package org.bookduet.screen.start

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.sources.Folders.Folder
import org.bookduet.sources.SourceKind
import org.bookduet.sources.Sources
import org.bookduet.store.Books
import org.bookduet.store.Connections
import org.bookduet.store.FormatCount
import org.bookduet.store.Refused

/** The folders the reader picked, and what was found in them. */
data class FoundOnPhone(
    val folders: List<Folder> = emptyList(),
    val formats: List<FormatCount> = emptyList(),
    val refused: List<Refused> = emptyList(),
    /** Whether they are looked through now. */
    val looking: Boolean = false
)

/** What one can do in [PhoneFoldersScreen]. */
class FolderActions(
    val add: () -> Unit,
    val look: () -> Unit,
    val remove: (Folder) -> Unit,
    val unreadable: () -> Unit,
    val done: () -> Unit
)

/** Work in the folders goes on when the screen is left. */
@SingleIn(AppScope::class)
@Inject
class PhoneFolders(
    private val sources: Sources,
    private val books: Books,
    private val connections: Connections,
    private val scope: CoroutineScope
) {
    private val kind get() = sources.kinds.first { it.shown.group == SourceKind.Group.Phone }.id

    /** The source all the folders are, once there is one. */
    private val source: Flow<String?> =
        sources.connected.map { all -> all.find { it.kind == kind }?.id }.distinctUntilChanged()

    private val adding = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val found: Flow<FoundOnPhone> = source.flatMapLatest { id ->
        val folders = id?.let { sources.source(it)?.folders } ?: return@flatMapLatest flowOf(FoundOnPhone())
        combine(folders.all(), books.formats(id), connections.refused(), sources.checking) { all, formats, no, now ->
            FoundOnPhone(all, formats, no, id in now)
        }
    }

    fun add(folder: String) = scope.launch {
        adding.withLock {
            val id = source.first()
            if (id == null) {
                sources.connect(kind, SourceKind.Answers(SourceKind.Way.Password, folder))
            } else {
                sources.source(id)?.folders?.add(folder)
            }
        }
        look()
    }

    fun remove(folder: Folder) = scope.launch {
        source.first()?.let { sources.source(it) }?.folders?.remove(folder.address)
        look()
    }

    fun look() = scope.launch { source.first()?.let { sources.check(it) } }
}
