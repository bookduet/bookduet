package org.bookduet.screen.connect

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.sources.detailsOf

/**
 * What two screens share while a source is being connected: the form, and the details behind it. Nothing of it is
 * stored before the server has said yes.
 */
@SingleIn(AppScope::class)
@Inject
class Drafts(private val secrets: Secrets) {
    private val details = ConcurrentHashMap<String, MutableStateFlow<ConnectionDetails>>()

    /** An address typed into the form of one kind, on its way to the form of another. */
    var address: String? = null

    /** The details for a new source, or for [source], at first as it has them now. */
    internal suspend fun details(source: String?): MutableStateFlow<ConnectionDetails> {
        val key = source.orEmpty()
        details[key]?.let { return it }
        val now = MutableStateFlow(if (source == null) ConnectionDetails() else detailsOf(secrets.of(source)))
        return details.putIfAbsent(key, now) ?: now
    }

    internal fun forget(source: String?) {
        details -= source.orEmpty()
    }
}
