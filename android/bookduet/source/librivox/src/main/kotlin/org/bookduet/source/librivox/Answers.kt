package org.bookduet.source.librivox

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.bookduet.sources.Facts
import org.bookduet.sources.Names
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile

@Serializable
internal class Answer(val response: Found) {
    @Serializable
    class Found(val docs: List<Recording>)
}

/** What the Internet Archive says of one. A field with several values is a list, one with a single value isn't. */
@Serializable
internal class Recording(
    val identifier: String,
    val title: String = "",
    private val creator: JsonElement? = null,
    private val language: JsonElement? = null,
    private val runtime: String? = null,
    private val description: JsonElement? = null
) {
    val creators get() = creator.all().joinToString(", ")
    val isBook get() = language.all().isNotEmpty() && Makers.none { it in creators }

    fun asFound(cover: String): FoundBook {
        val language = Facts.language(language.all().first())
        val russian = language == Russian
        val text = Facts.plain(description.all().joinToString(" ")).orEmpty()
        val reader = Reader.find(text)
        return FoundBook(
            identifier,
            Names.title(if (russian) inRussian(title) ?: inRussian(opening(text)) ?: title else title),
            if (russian) russianAuthor() else creator.all().joinToString(", ", transform = Names::person),
            listOf(FoundFile("mp3", narrator = reader?.groupValues?.get(1), minutes = minutesOf(runtime))),
            language = language,
            about = text.drop(
                (reader ?: Opening.find(text))?.range?.last?.plus(1) ?: 0
            ).substringBefore("For further information, incl")
                .substringBefore("For more free audio").trim(' ', '.', ':', '\n').ifEmpty { null },
            minutes = minutesOf(runtime),
            cover = cover
        )
    }

    /** "Горе от ума" from "Woe from Wit:: Горе от ума", and null from "Childhood". */
    private fun inRussian(text: String): String? =
        text.replace(Regex("\\[[^]]*]|\\s*\\([^()\\p{IsCyrillic}]*\\)"), "").split(Regex("::| - |[/()]"))
            .find(Cyrillic::containsMatchIn)?.trim()?.replace(Regex("^[A-Za-z]+\\s+"), "")

    /** Its description begins "LibriVox recording of Childhood (Детство [Detstvo]) by Leo Tolstoy." */
    private fun opening(text: String) = text.substringBefore(" by ").substringAfter("recording of ", "")

    private fun russianAuthor(): String {
        val names = creator.all().flatMap { it.split("/", " - ") }.map { it.trim() }
        val said = names.find(Cyrillic::containsMatchIn) ?: names.firstOrNull().orEmpty()
        return said.split(";").joinToString(", ") { Names.inRussian(Names.person(it)) }
    }

    companion object {
        val Asked = listOf("identifier", "title", "creator", "language", "runtime", "description")
        private val Makers = listOf("covermakers", "LibriVox Volunteers")

        private const val Name = "\\p{Lu}[\\p{L}'-]+"

        private val Opening = Regex("^LibriVox recording of .*? by .*?\\p{Ll}\\.", RegexOption.IGNORE_CASE)

        /** The name may end the sentence, or run on into the next one. */
        private val Reader = Regex(
            "Read (?:in \\w+ )?by ((?:$Name|\\p{Lu}\\.)(?: (?:$Name|\\p{Lu}\\.)){0,2} $Name(?= ?\\.)|" +
                "$Name (?:\\p{Lu}\\. )?$Name)"
        )
    }
}

@Serializable
internal class Files(val files: List<File> = emptyList()) {
    @Serializable
    class File(
        val name: String,
        val format: String? = null,
        val title: String? = null,
        private val track: String? = null,
        private val length: String? = null,
        val size: String? = null
    ) {
        /** "3" or "3/25". */
        val number get() = track?.substringBefore('/')?.toIntOrNull() ?: Int.MAX_VALUE
        val seconds get() = secondsOf(length)
    }
}

private fun JsonElement?.all(): List<String> = when (this) {
    is JsonArray -> flatMap { it.all() }
    is JsonPrimitive -> listOf(content)
    else -> emptyList()
}

/** "7:43:49", "42:06", "1114.76", and "08:28.25", which means hours too. */
internal fun secondsOf(length: String?): Long? {
    val said = length ?: return null
    if (':' !in said) return said.toDoubleOrNull()?.toLong()
    return said.split(':', '.').fold(0L) { all, part -> all * Sixty + (part.trim().toLongOrNull() ?: return null) }
}

private fun minutesOf(length: String?) = secondsOf(length)?.div(Sixty)?.toInt()

private const val Sixty = 60
