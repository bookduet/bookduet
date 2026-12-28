package org.bookduet.store

/** As many ratings as one can call many, and what a book has to prove with them. */
private const val Many = 1000

/** The place of a book that nobody rated. */
const val Unproven = 3.5

/** From so many ratings on, a score is more than the word of a few. Our server's `order.ts` has the same number. */
const val Proven = 100

/**
 * Where a book stands in every list that has the best first: a high score and many ratings together come first, neither
 * alone. Our server does the same sum in score/score.ts, and both must answer the cases in
 * docs/bookduet/rules/score.json. The database keeps the result in [Work.worth].
 */
fun worthOf(score: Double, ratings: Int): Double = (score * ratings + Unproven * Many) / (ratings + Many)

/** The same in a question that has both as `:score` and `:ratings`. Null when there is no score. */
internal const val WorthOfAsked = "(:score * :ratings + $Unproven * $Many) / (:ratings + $Many)"
