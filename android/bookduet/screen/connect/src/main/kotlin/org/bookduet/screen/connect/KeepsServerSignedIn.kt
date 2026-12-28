package org.bookduet.screen.connect

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.history.AccountLogin
import org.bookduet.library.history.HistoryFormat
import org.bookduet.ratings.PhoneSites
import org.bookduet.server.SourceChange
import org.bookduet.sources.SourceProblem

/** Gives our server the key of today: the one it had ends after a few days. A server that is new gets its first. */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@Inject
class KeepsServerSignedIn(
    private val formats: Set<HistoryFormat>,
    private val login: AccountLogin,
    private val sources: ServerSources,
    private val phone: PhoneSites,
    private val scope: CoroutineScope
) : AtStart {
    override fun start() {
        scope.launch {
            formats.forEach { format ->
                val account = format.account?.takeIf { login.of(it) != null && phone.isOn(format.id) } ?: return@forEach
                try {
                    tell(format.id, login.token(account))
                } catch (_: SourceProblem) {
                    // The next start of the app tries again.
                }
            }
        }
    }

    private suspend fun tell(source: String, token: String) {
        val server = sources.now.first { it != ServerSources.View.Asking } as? ServerSources.View.Known ?: return
        // One whose scores the reader doesn't want has no use for the key.
        if (server.all.any { it.id == source && it.on }) sources.change(source, SourceChange(token = token))
    }
}
