package org.bookduet.library

import org.bookduet.sources.SavingRules

/** What the reader lets the [source] do, of what it can. */
class SourceChoices(source: String) {
    val aloud = choice("source.$source.aloud", true)
    val places = choice("source.$source.places", true)
    val stats = choice("source.$source.stats", true)
}

/** The rules for downloads. Whatever downloads reads them from the database itself. */
object DownloadChoices {
    val wifiOnly = choice(SavingRules.WifiOnly, SavingRules.WifiOnlyAtFirst)
    val removeFinished = choice(SavingRules.RemoveFinished, SavingRules.RemoveFinishedAtFirst)
}
