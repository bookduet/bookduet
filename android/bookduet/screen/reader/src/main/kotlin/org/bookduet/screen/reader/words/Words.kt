package org.bookduet.screen.reader.words

import dev.zacsweers.metro.Inject
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.bookduet.library.Settings
import org.bookduet.library.choice

/** What a dictionary says about a word. [from] is its name, or null for Wiktionary. */
data class Meaning(val word: String, val html: String, val from: Dictionary?)

object WordChoices {
    /** The language the reader wants words in. */
    val TranslateTo get() = choice("words.translateTo", Locale.getDefault().language.ifEmpty { "en" })

    /** Asking Wiktionary tells it the word, so the reader has to want it. */
    val Online = choice("words.online", false)
}

/** Looks a word up: in the dictionaries on the phone and, if the reader has chosen so, in Wiktionary. */
@Inject
class Words(
    private val dictionaries: Dictionaries,
    private val wiktionary: Wiktionary,
    private val settings: Settings
) {
    suspend fun find(text: String, language: String?): List<Meaning> {
        val forms = formsOf(text)
        val to = settings.of(WordChoices.TranslateTo).first()
        val here = withContext(Dispatchers.IO) {
            dictionaries.onPhone.value.filter { it.from == null || language == null || it.from == language.take(2) }
                .sortedBy { if (it.to == to && it.from != to) 0 else 1 }
                .flatMap { from -> explained(from, forms).map { Meaning(it.word, it.html, from) } }
        }
        if (here.isNotEmpty() || forms.isEmpty() || !settings.of(WordChoices.Online).first()) return here
        return listOfNotNull(wiktionary.find(forms, language, to))
    }

    /** A dictionary with a broken place is still good for other words. */
    private fun explained(from: Dictionary, forms: List<String>): List<Explained> = try {
        dictionaries.open(from).find(forms)
    } catch (_: IOException) {
        emptyList()
    }
}
