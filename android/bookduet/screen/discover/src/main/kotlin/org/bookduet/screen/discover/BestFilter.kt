package org.bookduet.screen.discover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.bookduet.library.Choice
import org.bookduet.library.Settings
import org.bookduet.server.BestAsked
import org.bookduet.suggestions.Known
import org.bookduet.suggestions.ReadersWays
import org.bookduet.suggestions.Suggestion

/** What the reader wants to see in the lists of the best books. */
@Serializable
data class BestFilter(
    /** One rating site's own list, by its id. Null for all combined. */
    val from: String? = null,
    /** Empty for all of them. */
    val languages: List<String> = emptyList(),
    val unread: Boolean = true,
    val audio: Boolean = false,
    val free: Boolean = false,
    val yours: Boolean = false,
    val atLeast: Int = 0
) {
    /** For a list that comes whole, as a shop makes it: whether [one] stays in it. */
    fun keeps(one: Suggestion, known: Known): Boolean = !known.isRefused(one) && !(unread && known.isRead(one)) &&
        (languages.isEmpty() || one.book.language == null || one.book.language in languages) &&
        (!audio || one.book.audio || one.yours?.hasAudio == true) && (!yours || one.yours != null) &&
        one.ratings >= atLeast
}

/** The filter as the reader last left it. */
@SingleIn(AppScope::class)
@Inject
class KeptFilter(private val settings: Settings, ways: ReadersWays) {
    private val one = Mutex()

    /** The languages are the reader's own until they choose others. */
    val now: Flow<BestFilter> = combine(settings.of(Chosen), ways.languages) { chosen, languages ->
        chosen ?: BestFilter(languages = languages)
    }

    /** That of the list that was opened last: what the filter counts is in the same order. */
    val order = MutableStateFlow(BestAsked.Order.Loved)

    /**
     * Each change starts from the one before it, also when two are asked for at once. It counts also when the sheet
     * is closed right after it.
     */
    suspend fun change(how: (BestFilter) -> BestFilter) =
        withContext(NonCancellable) { one.withLock { settings.set(Chosen, how(now.first())) } }

    private companion object {
        val Chosen = Choice<BestFilter?>("discover.filter", null, Json::encodeToString) {
            try {
                Json.decodeFromString<BestFilter>(it)
            } catch (_: SerializationException) {
                null
            }
        }
    }
}
