package org.bookduet.screen.discover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.bookduet.library.AtStart
import org.bookduet.library.Choice
import org.bookduet.library.Settings
import org.bookduet.library.Undo
import org.bookduet.server.Advice
import org.bookduet.suggestions.FreeShelf
import org.bookduet.suggestions.ReadersWays

/** A search that found nothing, to be tried again. */
@Serializable
data class Wish(val text: String, val askedAt: Long, val found: Boolean = false)

/** Remembers what nobody had, and looks for it again once a day while the app is used. */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class Later(
    private val settings: Settings,
    private val advice: Advice,
    private val free: FreeShelf,
    private val ways: ReadersWays,
    private val clock: Clock,
    private val scope: CoroutineScope
) : AtStart {
    val wishes: Flow<List<Wish>> = settings.of(Wishes)

    suspend fun remember(text: String): Undo {
        change { all -> all.filter { it.text != text } + Wish(text, clock.millis()) }
        return Undo { forget(text) }
    }

    suspend fun forget(text: String) = change { all -> all.filter { it.text != text } }

    override fun start() {
        scope.launch { ask() }
    }

    internal suspend fun ask() {
        val due = wishes.first().filter { !it.found && clock.millis() - it.askedAt >= 1.days.inWholeMilliseconds }
        due.forEach { wish ->
            val found = isThere(wish.text) ?: return@forEach
            change { all -> all.map { if (it == wish) Wish(it.text, clock.millis(), found) else it } }
        }
    }

    /** Null when nobody could be asked. */
    private suspend fun isThere(text: String): Boolean? {
        val here = free.has(text)
        if (here == true) return true
        val told = advice.search(text, ways.country.first(), ways.languages.first()).lastOrNull()?.takeIf { !it.old }
        return if (told == null && here == null) null else told?.what?.books.orEmpty().isNotEmpty()
    }

    private suspend fun change(how: (List<Wish>) -> List<Wish>) = settings.set(Wishes, how(wishes.first()))

    private companion object {
        val Wishes = Choice<List<Wish>>("discover.later", emptyList(), Json::encodeToString) {
            try {
                Json.decodeFromString<List<Wish>>(it)
            } catch (_: SerializationException) {
                null
            }
        }
    }
}
