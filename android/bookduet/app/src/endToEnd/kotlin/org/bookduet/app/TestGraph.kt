package org.bookduet.app

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import org.bookduet.app.world.DrawnSpeech
import org.bookduet.player.EngineSpeech
import org.bookduet.player.Speech
import org.bookduet.sources.ConnectedSources
import org.bookduet.sources.Source
import org.bookduet.sources.Sources

/** The whole app with what only a real phone or a real server has taken from the [World]. */
@DependencyGraph(AppScope::class)
interface TestGraph : DuetGraph {
    val scope: CoroutineScope

    @DependencyGraph.Factory
    interface Factory : DuetGraph.Factory<TestGraph>
}

/** A source the world gives answers for one that is connected. */
@ContributesBinding(AppScope::class, replaces = [ConnectedSources::class])
@SingleIn(AppScope::class)
@Inject
class WorldSources(private val real: ConnectedSources) : Sources by real {
    private val world = World.now

    /** Null also for one whose kind isn't built yet. */
    override suspend fun source(id: String): Source? = world.sources[id] ?: run {
        val kind = connected.first().find { it.id == id }?.kind
        if (kinds.any { it.id == kind }) real.source(id) else null
    }
}

@ContributesBinding(AppScope::class, replaces = [EngineSpeech::class])
@SingleIn(AppScope::class)
@Inject
class WorldSpeech : Speech by DrawnSpeech
