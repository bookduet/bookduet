package org.bookduet.sharing

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import org.bookduet.server.ReadersTaste
import org.bookduet.server.SharedBooks
import org.bookduet.server.SharedTaste
import org.bookduet.server.TasteSent
import org.bookduet.store.Setting
import org.bookduet.store.SettingRows
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes

/** What the reader says of their taste: in words, by genres, authors and themes, and how well known it should be. */
@Inject
class SharedTastes(private val tastes: Tastes, private val settings: SettingRows) {

    internal suspend fun share(theirs: SharedTaste, there: SharedBooks, ledger: Ledger) {
        val merged = Merged(here(), theirs.asMap(), ledger.of<Map<String, String>>(Area).orEmpty())
        if (merged.tell.isNotEmpty()) there.say(merged.all.asTaste())
        val unknown = merged.take.filterNot { (what, value) -> take(what, value) }
        ledger.note(Area, merged.all - unknown.keys)
    }

    private suspend fun here(): Map<String, String> {
        val chosen = settings.all().first().associate { it.name to it.value }
        val liked = tastes.all().first().filter { it.name.length <= LongestName }
            .associate { "${it.kind}$Of${it.name}" to if (it.liked) Like else Never }
        return liked + inWords(
            chosen[ReadersTaste.Words].orEmpty(),
            chosen[ReadersTaste.Popular]?.toIntOrNull() ?: ReadersTaste.PopularAtFirst
        )
    }

    private fun SharedTaste.asMap() = likes.associate { "${it.kind}$Of${it.name}" to Like } +
        never.associate { "${it.kind}$Of${it.name}" to Never } + inWords(words, popular)

    /** Only what the reader said: nothing isn't an answer. */
    private fun inWords(words: String, popular: Int) = buildMap {
        words.trim().take(LongestWords).ifEmpty { null }?.let { put(Words, it) }
        if (popular != ReadersTaste.PopularAtFirst) put(Popular, "$popular")
    }

    private fun Map<String, String>.asTaste() = SharedTaste(
        words = get(Words).orEmpty(),
        likes = named(Like),
        never = named(Never),
        popular = get(Popular)?.toInt() ?: ReadersTaste.PopularAtFirst
    )

    private fun Map<String, String>.named(how: String) = filter { (what, value) -> Of in what && value == how }.keys
        .map { TasteSent.Named(it.substringBefore(Of), it.substringAfter(Of)) }

    /** False for a kind that only a newer website knows. Were it agreed on, it would look taken back next time. */
    private suspend fun take(what: String, value: String?): Boolean {
        val setting = Settings[what]
        if (setting != null) {
            if (value == null) settings.delete(setting) else settings.put(Setting(setting, value))
            return true
        }
        val kind = TasteKind.entries.find { it.name == what.substringBefore(Of) } ?: return false
        val name = what.substringAfter(Of)
        if (value == null) tastes.delete(kind, name) else tastes.put(Taste(0, kind, name, liked = value == Like))
        return true
    }

    private companion object {
        const val Area = "taste"
        const val Words = "words"
        const val Popular = "popular"
        val Settings = mapOf(Words to ReadersTaste.Words, Popular to ReadersTaste.Popular)

        /** Between a kind and a name. The other two have none. */
        const val Of = "|"
        const val Like = "like"
        const val Never = "never"

        /** The server takes no longer ones. */
        const val LongestName = 300
        const val LongestWords = 5_000
    }
}
