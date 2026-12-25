package org.bookduet.screen.stats

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.AtStart
import org.bookduet.library.Settings
import org.bookduet.library.choice

/** Whether to say so when an award is earned. */
internal val TellAwards = choice("tellAwards", false)

/** Says when an award is earned, if the reader wants to hear of it. Those from before that are old news. */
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
            settings.of(TellAwards).collectLatest { on -> if (on) tell() }
        }
    }

    /** Every page that is turned may earn one, and working them all out takes a while: nobody waits for this. */
    internal suspend fun tell(pause: Long = 60_000) {
        var known: Set<Award>? = null
        stats.changes.conflate().collect {
            val awards = stats.awards.first()
            newsIn(awards, known)?.let(notices::earned)
            known = known.orEmpty() + awards.earned
            delay(pause)
        }
    }
}

/** The best award that isn't in [known]. Null before anything is known. One can be earned again each year. */
internal fun newsIn(awards: Awards, known: Set<Award>?): Award? = known?.let { old ->
    awards.earned.firstOrNull { new -> old.none { it.isLike(new) } }
}

private fun Award.isLike(other: Award) = what == other.what && number == other.number && on.year == other.on.year
