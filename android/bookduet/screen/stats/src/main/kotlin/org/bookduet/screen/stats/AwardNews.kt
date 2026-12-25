package org.bookduet.screen.stats

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Settings
import org.bookduet.library.choice

/** Whether to say so when an award is earned. */
internal val TellAwards = choice("tellAwards", false)

/** Says when an award is earned, if the reader wants to hear of it. Those from before that are old news. */
@OptIn(ExperimentalCoroutinesApi::class)
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@Inject
class AwardNews(
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val stats: ReadingStats,
    private val notices: Notices
) : AtStart {

    override fun start() {
        scope.launch {
            var known: Set<Pair<AwardFor, Int>>? = null
            settings.of(TellAwards).flatMapLatest { on ->
                known = null
                if (on) stats.awards else emptyFlow()
            }.conflate().collect { awards ->
                newsIn(awards, known)?.let(notices::earned)
                known = awards.earned.map { it.what to it.number }.toSet()
                // Every page that is turned asks again; nobody waits for this.
                delay(OnceAMinute)
            }
        }
    }

    private companion object {
        const val OnceAMinute = 60_000L
    }
}

/** The best award that isn't in [known]. Null before anything is known. */
internal fun newsIn(awards: Awards, known: Set<Pair<AwardFor, Int>>?): Award? =
    if (known == null) null else awards.earned.firstOrNull { it.what to it.number !in known }
