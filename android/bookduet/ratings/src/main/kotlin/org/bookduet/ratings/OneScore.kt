package org.bookduet.ratings

import kotlin.math.floor

// One score out of 5 from sites with different scales. Our server does the same sum in score/score.ts, and both must
// answer the cases in docs/bookduet/rules/score.json.

/** How the ratings of one site are spread, in the site's own numbers. */
data class Scale(
    /** What a usual book gets. */
    val usual: Double,
    /** How far books lie apart. */
    val apart: Double,
    /** How far the readers of one book lie apart. */
    val voters: Double,
    /** What sites go on to disagree about, however many people rate. */
    val floor: Double,
    /** From 0 to 1. */
    val trust: Double
)

/** What one site says, in its own numbers. */
data class Mark(val scale: Scale, val value: Double, val ratings: Int)

/** Null when nobody rated it. Few ratings pull it to a usual book, many bring it to what they say. */
fun scoreOf(marks: List<Mark>): Double? {
    val rated = marks.filter { it.ratings > 0 }
    if (rated.isEmpty()) return null
    return onOurScale(rated.sumOf { it.weight() * it.above() } / (1 + rated.sumOf { it.weight() }))
}

/** One site's own rating on our scale, as it is: for showing beside the others. */
fun onOurScale(mark: Mark): Double = onOurScale(mark.above())

/** A half goes up, as on our server. */
private fun onOurScale(above: Double) = floor((Typical + Step * above).coerceIn(1.0, Best) * Hundred + Half) / Hundred

/** How far above that site's usual book, in steps between books. */
private fun Mark.above() = (value - scale.usual) / scale.apart

private fun Mark.weight() =
    scale.trust * scale.apart * scale.apart / (scale.voters * scale.voters / ratings + scale.floor * scale.floor)

/** What a usual book gets, and how much each step above it adds. */
const val Typical = 4.0
private const val Step = 0.3
private const val Best = 5.0
private const val Hundred = 100
private const val Half = 0.5
