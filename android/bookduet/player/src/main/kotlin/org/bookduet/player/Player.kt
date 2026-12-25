package org.bookduet.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.bookduet.library.Listening
import org.bookduet.library.Playing
import org.bookduet.library.Sleep
import org.bookduet.library.Voice

/** Holds the place of the player until step 2 builds it. */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class Player : Listening {
    override val now: StateFlow<Playing?> = MutableStateFlow(null)

    override fun play(work: Long, voice: Voice?, atMillis: Long?) = Unit
    override fun pause() = Unit
    override fun resume() = Unit
    override fun skip(seconds: Int) = Unit
    override fun seek(atMillis: Long) = Unit
    override fun speed(speed: Float) = Unit
    override fun sleep(sleep: Sleep?) = Unit
    override fun stop() = Unit
}
