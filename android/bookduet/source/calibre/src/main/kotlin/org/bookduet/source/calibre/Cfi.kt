package org.bookduet.source.calibre

/**
 * Calibre names a place in a book without the package document: "epubcfi(/4/2/6:3)" is in the second file, where
 * everyone else writes "epubcfi(/6/4!/2/6:3)".
 */
internal object Cfi {
    private val Theirs = Regex("""epubcfi\(/(?<file>\d+)(?<path>/?.*)\)""")
    private val Ours = Regex(
        """epubcfi\(/6/(?<file>\d+)(?:\[[^]]*])?!(?<path>[^,]*)(?:,(?<start>[^,]*),(?<end>[^,]*))?\)"""
    )

    fun fromCalibre(cfi: String): String? =
        Theirs.matchEntire(cfi)?.run { "epubcfi(/6/${part("file")}!${part("path")})" }

    fun toCalibre(cfi: String): String? =
        Ours.matchEntire(cfi)?.run { "epubcfi(/${part("file")}${part("path")}${part("start")})" }

    /** A passage in the [index]th file, from [start] to [end], as one CFI. */
    fun passage(index: Int, start: String, end: String): String {
        val both = start.steps().zip(end.steps()).takeWhile { (a, b) -> a == b }.joinToString("") { it.first }
        return "epubcfi(/6/${(index + 1) * 2}!$both,${start.removePrefix(both)},${end.removePrefix(both)})"
    }

    /** The other way round: the file, the start and the end. A place without a length is no passage. */
    fun parts(cfi: String): Triple<Int, String, String>? = Ours.matchEntire(cfi)?.run {
        val path = part("path")
        val end = part("end").ifEmpty { return null }
        Triple(part("file").toInt() / 2 - 1, path + part("start"), path + end)
    }

    private fun String.steps() = split(Regex("(?=/)")).filter { it.isNotEmpty() }

    private fun MatchResult.part(name: String) = groups[name]?.value.orEmpty()
}
