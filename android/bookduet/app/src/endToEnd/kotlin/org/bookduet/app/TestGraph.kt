package org.bookduet.app

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import org.bookduet.history.hardcover.HardcoverApp
import org.bookduet.history.hardcover.RegisteredApp
import org.bookduet.library.sync.AndroidPhone
import org.bookduet.library.sync.ThisPhone
import org.bookduet.player.EngineSpeech
import org.bookduet.player.Speech
import org.bookduet.sources.ConnectedSources
import org.bookduet.sources.Source
import org.bookduet.sources.Sources

/** The whole app with what only a real phone or a real server has taken from the [World]. */
@DependencyGraph(AppScope::class)
interface TestGraph : DuetGraph {
    @DependencyGraph.Factory
    interface Factory : DuetGraph.Factory<TestGraph>
}

/** A source the world gives answers for one that is connected. */
@ContributesBinding(AppScope::class, replaces = [ConnectedSources::class])
@SingleIn(AppScope::class)
@Inject
class WorldSources(private val real: ConnectedSources) : Sources by real {
    private val world = World.now

    override suspend fun source(id: String): Source? = world.sources[id] ?: real.source(id)
}

/** Every test runs on the same machine, but a reader has more than one phone. */
@ContributesBinding(AppScope::class, replaces = [AndroidPhone::class])
@SingleIn(AppScope::class)
@Inject
class WorldPhone : ThisPhone {
    override val name = World.now.me
    override val id = "id of $name"
}

@ContributesBinding(AppScope::class, replaces = [EngineSpeech::class])
@SingleIn(AppScope::class)
@Inject
class WorldSpeech : Speech by World.now.speech

/** A copy of the app that Hardcover knows. */
@ContributesBinding(AppScope::class, replaces = [RegisteredApp::class])
@Inject
class WorldApp : HardcoverApp {
    override fun id() = "app"
}
