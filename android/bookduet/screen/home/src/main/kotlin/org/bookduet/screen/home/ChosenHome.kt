package org.bookduet.screen.home

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.map
import org.bookduet.library.ArrangedHome
import org.bookduet.library.Settings

@ContributesBinding(AppScope::class)
@Inject
class ChosenHome(private val settings: Settings) : ArrangedHome {
    override fun parts() = settings.of(HomePart.Chosen).map { parts -> parts.map { it.name } }
}
