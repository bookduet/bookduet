package org.bookduet.screen.settings.country

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import dev.zacsweers.metro.Inject
import java.util.Locale

/** The app's own language, which Android keeps: the phone's settings show the same choice. */
@Inject
class Languages(private val context: Context) {
    private val manager get() = context.getSystemService(LocaleManager::class.java)

    /** Those the app is translated into; the build writes the list. */
    fun all(): List<Locale> {
        val known = LocaleConfig(context).supportedLocales ?: return listOf(Locale.UK)
        return (0 until known.size()).map { known[it] }
    }

    /** Null while the app follows the phone. */
    fun chosen(): Locale? = manager.applicationLocales.takeIf { !it.isEmpty }?.get(0)

    /** Restarts the screen in the new language. */
    fun choose(language: Locale?) {
        manager.applicationLocales = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList(language)
    }

    /** The one the app speaks now, which is the first when it has none of the phone's. */
    fun now(): Locale {
        val phone = context.resources.configuration.locales
        val all = all()
        return (0 until phone.size()).firstNotNullOfOrNull { at -> all.find { it.language == phone[at].language } }
            ?: all.first()
    }
}

/** In that language itself, so that who can't read the present one finds their own. */
internal fun Locale.ownName(): String = getDisplayLanguage(this).replaceFirstChar { it.titlecase(this) }
