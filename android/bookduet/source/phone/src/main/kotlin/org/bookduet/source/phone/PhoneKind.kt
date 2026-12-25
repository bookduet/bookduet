package org.bookduet.source.phone

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Connection
import org.bookduet.store.Books
import org.bookduet.store.Connected
import org.bookduet.store.Connections
import org.bookduet.store.FolderFiles

/** Folders on this phone. All of them are one source; its first folder is the address it is connected with. */
@ContributesIntoSet(AppScope::class)
@Inject
class PhoneKind(
    private val context: Context,
    private val connections: Connections,
    private val files: FolderFiles,
    private val books: Books,
    private val scope: CoroutineScope
) : SourceKind {
    override val id = "phone"
    override val shown =
        SourceKind.Shown(R.string.phone_name, R.string.phone_about, R.drawable.source_phone, SourceKind.Group.Phone)
    override val signIn = null

    override suspend fun connect(answers: SourceKind.Answers): Connection = withContext(Dispatchers.IO) {
        val picked = Picked().with(answers.address, Documents(context.contentResolver))
        Connection(context.getString(R.string.phone_name), null, null, Json.encodeToString(picked))
    }

    override fun open(connected: Connected, secrets: Map<String, String>): Source =
        PhoneSource(connected.id, context, connections, files, books).also { scope.launch { it.giveBack() } }
}
