package org.bookduet.ui

import android.icu.text.MeasureFormat
import android.icu.text.NumberFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale

/** The size of a file as Android writes it, but without a nought after the point: "1 MB", "2.1 GB". */
fun sizeText(bytes: Long, locale: Locale = Locale.getDefault()): String {
    val (unit, by) = unitOf(bytes)
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, numbers(bytes / by, locale))
        .formatMeasures(Measure(bytes / by, unit))
}

/** [bytes] without its unit, to be read beside the [of]: "124" of "310 MB". */
fun sizeNumber(bytes: Long, of: Long, locale: Locale = Locale.getDefault()): String {
    val by = unitOf(of).second
    return numbers(of / by, locale).format(bytes / by)
}

private fun unitOf(bytes: Long): Pair<MeasureUnit, Double> = Units.firstOrNull { bytes >= it.second } ?: Units.last()

private fun numbers(value: Double, locale: Locale) =
    NumberFormat.getInstance(locale).apply { maximumFractionDigits = if (value < Ten) 1 else 0 }

private const val Ten = 10
private val Units = listOf(
    MeasureUnit.TERABYTE to 1e12,
    MeasureUnit.GIGABYTE to 1e9,
    MeasureUnit.MEGABYTE to 1e6,
    MeasureUnit.KILOBYTE to 1e3
)
