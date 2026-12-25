package org.bookduet.screen.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import java.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import org.bookduet.library.Choice
import org.bookduet.library.Settings
import org.bookduet.library.SourceChoices
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.Source
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.store.Connected
import org.bookduet.store.Connections

/** One connected source. */
internal data class SourceView(
    val connected: Connected? = null,
    val now: Long = 0,
    val checking: Boolean = false,
    val books: Int = 0,
    val saved: Int = 0,
    /** Null when it isn't divided, or hasn't said so yet. */
    val libraries: List<Library>? = null,
    /** What it can do for the reader, and whether it may. */
    val uses: Map<Use, Boolean> = emptyMap()
) {
    enum class Use { Aloud, Places, Stats }
}

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class SourceModel(
    @Assisted private val id: String,
    private val sources: Sources,
    private val settings: Settings,
    private val clock: Clock,
    /** The app's: a check and a removal go on when the reader leaves the screen. */
    private val scope: CoroutineScope,
    connections: Connections
) : ViewModel() {

    @AssistedFactory
    fun interface Factory {
        fun create(id: String): SourceModel
    }

    private val checking = MutableStateFlow(false)
    private val source = sources.connected.map { all -> all.find { it.id == id } }.distinctUntilChanged()

    /** The libraries are asked for on the network, and again when the reader has shown or hidden one. */
    private val able: Flow<Pair<List<Library>?, Map<SourceView.Use, Choice<Boolean>>>> =
        source.map { it?.options to it?.address }.distinctUntilChanged().andWhatItCan()

    internal val view = combine(
        source,
        connections.sizes().map { sizes -> sizes.find { it.source == id } },
        able,
        combine(minutes(), checking, ::Pair),
        usesOn()
    ) { connected, size, (libraries, can), (now, checking), on ->
        SourceView(
            connected,
            now,
            checking,
            size?.books ?: 0,
            size?.saved ?: 0,
            libraries,
            can.keys.associateWith { on.getValue(it) }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StopAfter), SourceView())

    internal fun check() {
        if (!checking.compareAndSet(expect = false, update = true)) return
        scope.launch {
            sources.check(id)
            checking.value = false
        }
    }

    internal fun use(use: SourceView.Use, on: Boolean) = viewModelScope.launch { settings.set(use.choice(), on) }

    internal fun remove() = scope.launch { sources.remove(id) }

    private fun SourceView.Use.choice() = SourceChoices(id).run {
        when (this@choice) {
            SourceView.Use.Aloud -> aloud
            SourceView.Use.Places -> places
            SourceView.Use.Stats -> stats
        }
    }

    private fun usesOn() = combine(SourceView.Use.entries.map { use -> settings.of(use.choice()).map { use to it } }) {
        it.toMap()
    }

    private fun Flow<Any?>.andWhatItCan() = transformLatest {
        val source = sources.source(id)
        val can = source?.uses().orEmpty().associateWith { it.choice() }
        emit(null to can)
        emit(source.libraries() to can)
    }

    private suspend fun Source?.libraries(): List<Library>? = try {
        this?.libraries?.all()
    } catch (_: SourceProblem) {
        null
    }

    private fun Source.uses() = listOfNotNull(
        SourceView.Use.Aloud.takeIf { narration != null },
        SourceView.Use.Places.takeIf { sync != null },
        SourceView.Use.Stats.takeIf { sync?.time == true }
    )

    /** "2 min ago" must not stay so. */
    private fun minutes() = flow {
        while (true) {
            emit(clock.millis())
            delay(TickEvery)
        }
    }

    private companion object {
        val TickEvery = 20.seconds
    }
}
