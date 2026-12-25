package org.bookduet.sources

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.Locale

/** What servers say of a book in many ways, in the one the app keeps. */
object Facts {
    /** "ru" from "rus", "ru-RU", "Russian" or "русский". Null when it can't be told. */
    fun language(said: String?): String? {
        val text = said?.trim()?.lowercase()?.ifEmpty { null } ?: return null
        val code = text.substringBefore('-').substringBefore('_')
        return if (code in Codes) code else Names[text] ?: Names[code]
    }

    /** What servers may call the language [code]: "nld", "dut", "Dutch" and "Nederlands" for "nl". */
    fun names(code: String): Collection<String> = Names.filterValues { it == code }.keys

    /** The text of [html], paragraph by paragraph. */
    fun plain(html: String?): String? = html?.replace(Regex("\\s+"), " ")
        ?.replace(Regex("(?i)<br ?/?>|</(p|div|li|h\\d)>"), "\n")?.replace(Regex("<[^>]*>"), "")
        ?.replace(Regex("&(#x?[0-9a-fA-F]+|\\w+);")) { letter(it.groupValues[1]) ?: it.value }
        ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.joinToString("\n")?.ifEmpty { null }

    private fun letter(name: String): String? = when {
        name.startsWith("#x") -> name.drop(2).toIntOrNull(radix = 16)
        name.startsWith("#") -> name.drop(1).toIntOrNull()
        else -> return Letters[name]
    }?.takeIf(Character::isValidCodePoint)?.let(Character::toString)

    /** The year of "1925-01-01T00:00:00Z", "1925" or "January 1925". Null for a server's "no date". */
    fun year(date: String?): Int? =
        date?.let { Regex("\\d{4}").find(it) }?.value?.toInt()?.takeIf { it in FirstBook..LastBook }

    /** Milliseconds since 1970. */
    fun millis(time: String?): Long? = try {
        when {
            time == null -> null
            'T' !in time -> LocalDate.parse(time).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
            time.last().isDigit() && '+' !in time && time.count { it == '-' } == 2 -> Instant.parse(
                "${time}Z"
            ).toEpochMilli()
            else -> OffsetDateTime.parse(time).toInstant().toEpochMilli()
        }
    } catch (_: DateTimeParseException) {
        null
    }

    fun time(millis: Long): String = Instant.ofEpochMilli(millis).toString()

    private val Codes = Locale.getISOLanguages().toSet()
    private val Names = Codes.flatMap { code ->
        val language = Locale.forLanguageTag(code)
        val three = runCatching { language.isO3Language }.getOrNull()
        listOfNotNull(three, language.getDisplayLanguage(Locale.ENGLISH), language.getDisplayLanguage(language))
            .map { it.lowercase() to code }
    }.toMap() + mapOf(
        "ger" to "de", "fre" to "fr", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "rum" to "ro",
        "per" to "fa", "ice" to "is", "geo" to "ka", "arm" to "hy", "wel" to "cy", "slo" to "sk", "alb" to "sq",
        "mac" to "mk", "baq" to "eu", "may" to "ms", "bur" to "my", "tib" to "bo", "mao" to "mi"
    )
    private val Letters = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "mdash" to "—",
        "ndash" to "–", "hellip" to "…", "laquo" to "«", "raquo" to "»", "ldquo" to "“", "rdquo" to "”",
        "lsquo" to "‘", "rsquo" to "’"
    )
    private const val FirstBook = 1000
    private const val LastBook = 2999
}
