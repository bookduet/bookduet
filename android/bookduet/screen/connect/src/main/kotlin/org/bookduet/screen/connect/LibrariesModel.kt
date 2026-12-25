package org.bookduet.screen.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.bookduet.sources.Libraries.Library
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources

@AssistedInject
class LibrariesModel(
    @Assisted private val source: String,
    private val sources: Sources,
    /** The app's: the books of what was shown or hidden come and go after the screen is left. */
    private val scope: CoroutineScope
) : ViewModel() {

    @AssistedFactory
    fun interface Factory {
        fun create(source: String): LibrariesModel
    }

    internal var libraries by mutableStateOf<List<Library>>(emptyList())
        private set
    internal var problem by mutableStateOf<Trouble?>(null)
        private set
    private var before = emptyList<Library>()

    init {
        load()
    }

    internal fun load() {
        problem = null
        viewModelScope.launch {
            try {
                before = sources.source(source)?.libraries?.all().orEmpty()
                libraries = before
            } catch (none: SourceProblem) {
                problem = Trouble.of(none.message)
            }
        }
    }

    internal fun show(library: Library, shown: Boolean) {
        libraries = libraries.map { if (it.id == library.id) it.copy(shown = shown) else it }
    }

    /** It isn't asked again when nothing was changed. */
    internal fun keep() {
        if (libraries == before) return
        val shown = libraries.filter { it.shown }.map { it.id }.toSet()
        scope.launch {
            try {
                sources.source(source)?.libraries?.show(shown)
            } catch (_: SourceProblem) {
                // The connection broke just now. The check says so on the source's own screen.
            }
            sources.check(source)
        }
    }
}
