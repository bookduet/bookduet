@file:Suppress("TooManyFunctions") // One for each kind of cell.

package org.bookduet.library.history

import java.text.DateFormatSymbols
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

// What people and programs write in a cell, made into what it means. Null for what can't be read: a wrong date is
// worse than none. Our server has the same rules in history/files/cells.ts, and docs/bookduet/rules/history.json has
// what both must answer.

private val Numbers = Regex("(\\d{1,4})[./\\-\\s]+(\\d{1,2})[./\\-\\s]+(\\d{1,4})(?!\\d)")
private val Words = Regex("\\p{L}+")
private val Digits = Regex("\\d+")
private val OnlyDigits = Regex("\\d{5,13}(\\.\\d+)?")
private val Years = 1900..2100
private val DaysOfSpreadsheets = 20_000L..75_000L
private val FirstOfSpreadsheets = LocalDate.of(1899, 12, 30)
private const val Century = 2000
private const val Months = 12
private const val YearDigits = 4
private const val MillisDigits = 13
private const val SecondsDigits = 10
private const val DateDigits = 8
private const val MonthDigits = 2
private const val MonthDays = 31

/** The names of the months where most of our readers are, long and short: "мая", "May", "Mai". */
private val MonthNames: Map<String, Int> = buildMap {
    listOf("en", "ru", "uk", "de", "fr", "es", "it", "pt", "pl", "nl").map(Locale::forLanguageTag).forEach { language ->
        val names = DateFormatSymbols.getInstance(language)
        listOf(names.months, names.shortMonths).forEach { months ->
            months.forEachIndexed { index, name ->
                if (name.isNotEmpty()) putIfAbsent(name.lowercase().trimEnd('.'), index + 1)
            }
        }
    }
}

/** A day, however it is written. [dayFirst] decides only where both orders are possible, as in 3/5/2025. */
fun dayOf(text: String, dayFirst: Boolean = true): LocalDate? = try {
    when {
        OnlyDigits.matches(text) -> dayOfNumber(text.substringBefore('.'))
        else -> Numbers.find(text)?.let { dayOfNumbers(it.groupValues.drop(1), dayFirst) } ?: dayOfWords(text)
    }?.takeIf { it.year in Years }
} catch (_: DateTimeException) {
    null
}

/** Whether 3/5/2025 is the third of May in [days], when one of them tells. */
fun dayFirstIn(days: Sequence<String>): Boolean? = days.firstNotNullOfOrNull { day ->
    val (a, b) = Numbers.find(day)?.groupValues?.drop(1)?.map { it.toInt() } ?: return@firstNotNullOfOrNull null
    when {
        a in Months + 1..MonthDays && b <= Months -> true
        b in Months + 1..MonthDays && a <= Months -> false
        else -> null
    }
}

private fun dayOfNumber(digits: String): LocalDate? = when {
    digits.length == MillisDigits -> Instant.ofEpochMilli(digits.toLong()).atOffset(ZoneOffset.UTC).toLocalDate()
    digits.length == SecondsDigits -> Instant.ofEpochSecond(digits.toLong()).atOffset(ZoneOffset.UTC).toLocalDate()
    digits.length == DateDigits -> digits.drop(YearDigits).chunked(MonthDigits) { it.toString().toInt() }
        .let { (month, day) -> LocalDate.of(digits.take(YearDigits).toInt(), month, day) }
    digits.toLong() in DaysOfSpreadsheets -> FirstOfSpreadsheets.plusDays(digits.toLong())
    else -> null
}

private fun dayOfNumbers(written: List<String>, dayFirst: Boolean): LocalDate? {
    val (a, b, c) = written.map { it.toInt() }
    return when {
        written[0].length == YearDigits -> if (b > Months) LocalDate.of(a, c, b) else LocalDate.of(a, b, c)
        written[2].length != YearDigits && written[2].length != 2 -> null
        else -> {
            val year = if (written[2].length == 2) Century + c else c
            val aIsDay = a > Months || (b <= Months && dayFirst)
            if (aIsDay) LocalDate.of(year, b, a) else LocalDate.of(year, a, b)
        }
    }
}

private fun dayOfWords(text: String): LocalDate? {
    val month = Words.findAll(text).firstNotNullOfOrNull { MonthNames[it.value.lowercase()] } ?: return null
    val numbers = Digits.findAll(text).map { it.value }.filter { it.length <= YearDigits }.toList()
    val year = numbers.find { it.length == YearDigits }?.toInt() ?: return null
    val day = numbers.find { it.length <= 2 }?.toInt() ?: return null
    return LocalDate.of(year, month, day)
}

private const val Best = 5
private const val Cents = 100.0

/** [text] on our scale, out of 5. Nobody gives nothing: 0 means the book wasn't rated. */
fun starsOf(text: String, outOf: Int = Best): Double? {
    val drawn = text.count { it == '★' }
    if (drawn > 0) return drawn.toDouble().takeIf { it <= Best }
    val parts = text.replace(',', '.').split('/', limit = 2).map { it.trim().toDoubleOrNull() }
    val best = parts.getOrElse(1) { outOf.toDouble() } ?: return null
    return parts[0]?.takeIf { it > 0 && it <= best }?.let { Math.round(it * Best / best * Cents) / Cents }
}

private const val LongIsbn = 13
private const val ShortIsbn = 10
private const val EvenWeight = 3
private const val Tens = 10

/** The long number of a book, also from the short one. Null for what a spreadsheet made of it: 9.78E+12. */
fun isbnOf(text: String): String? {
    val digits = text.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
    val long = when {
        text.contains('+') || text.contains('.') -> null
        digits.length == LongIsbn && digits.startsWith("97") -> digits
        digits.length == ShortIsbn -> "978${digits.dropLast(1)}".let { it + check(it) }
        else -> null
    }
    return long?.takeIf { it.all(Char::isDigit) && it.last() == check(it.dropLast(1)) }
}

private fun check(twelve: String): Char {
    val sum = twelve.mapIndexed { index, digit -> (digit - '0') * if (index % 2 == 0) 1 else EvenWeight }.sum()
    return '0' + (Tens - sum % Tens) % Tens
}

private val Spaces = Regex("\\s+")
private val InWords = (
    "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
        "eighteen nineteen twenty"
    ).split(' ')
private val InSeries = Regex(
    "^(.+?)\\s*\\(([^()]+?)[,;:]?\\s*(?:#|Book |Series Book |книга )\\s*([\\d.\\-–]+|${InWords.joinToString("|")})\\)$",
    RegexOption.IGNORE_CASE
)
private val Edition = Regex(
    "\\s*[(\\[](?:[^()\\[\\]]* Edition|Unabridged|Abridged|Kindle [^()\\[\\]]*)[)\\]]",
    RegexOption.IGNORE_CASE
)

/** The title without what shops add to it, and the series when it was in there: "Dune (Dune Chronicles #1)". */
fun titleAndSeries(text: String): Pair<String, String?> {
    // Without long runs of spaces: the expressions would try each place to begin and to end in them.
    val short = text.replace(Spaces, " ").trim().take(Limits.Letters)
    val title = short.replace(Edition, "").trim().ifEmpty { short }
    val (name, series) = InSeries.matchEntire(title)?.destructured ?: return title to null
    return name to series.trim()
}

/** The 1 of "Dune (Dune Chronicles #1)". Null for several books in one. */
fun numberInSeries(text: String): Int? {
    val title = text.replace(Spaces, " ").trim().take(Limits.Letters).replace(Edition, "").trim()
    val number = InSeries.matchEntire(title)?.groupValues?.last()?.lowercase() ?: return null
    return number.toIntOrNull() ?: InWords.indexOf(number).takeIf { it >= 0 }?.let { it + 1 }
}

/** The first author, first name first. [lastFirst] when the list always has "Le Guin, Ursula K.". */
fun authorOf(text: String, lastFirst: Boolean = false): String {
    val first = text.take(Limits.Letters).split(';', '&').firstOrNull { it.isNotBlank() }.orEmpty().trim()
    val parts = first.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    // "Christie, Agatha" is one author, "Neil Gaiman, Terry Pratchett" are two.
    val turned = parts.size == 2 && (lastFirst || ' ' !in parts[0]) && !parts[1].startsWith("Jr")
    return if (turned) "${parts[1]} ${parts[0]}" else parts.firstOrNull().orEmpty()
}
