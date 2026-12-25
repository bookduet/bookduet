package org.bookduet.screen.reader.look

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.bookduet.library.Choice
import org.bookduet.library.Settings
import org.bookduet.nav.PickedFile

/** The page's look and habits for every book, for the sheet over the page and the screens in the settings. */
class PageSettingsModel(private val settings: Settings, val fonts: Fonts) : ViewModel() {
    val look: Flow<PageLook> = settings.pageLook()

    fun <T> of(choice: Choice<T>): Flow<T> = settings.of(choice)

    fun <T> set(choice: Choice<T>, value: T) {
        viewModelScope.launch { settings.set(choice, value) }
    }

    /** Chooses the font too: that is why it was added. False when it isn't one. */
    suspend fun add(font: PickedFile): Boolean {
        val new = fonts.add(font) ?: return false
        settings.set(PageChoices.Font, new.id)
        return true
    }

    fun remove(font: PageFont) {
        viewModelScope.launch { fonts.remove(font) }
    }
}
