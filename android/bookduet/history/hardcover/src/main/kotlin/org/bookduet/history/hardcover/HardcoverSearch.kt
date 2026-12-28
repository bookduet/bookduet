package org.bookduet.history.hardcover

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.bookduet.sources.SourceProblem

private const val Question = "query ByName(\$words: String!) " +
    "{ search(query: \$words, query_type: \"Book\", per_page: 10, page: 1) { error results } }"

/** The books Hardcover finds for [words]. */
internal suspend fun HardcoverApi.search(token: String, words: String): List<HardcoverBook> {
    val found = ask<Found>(token, Question, buildJsonObject { put("words", words) }).search
    if (found == null || found.error != null) throw SourceProblem.Broken("Hardcover found an error instead of books")
    return found.results?.hits.orEmpty().map { it.document }
}

@Serializable
internal class HardcoverBook(
    val id: String = "",
    val title: String = "",
    @SerialName("author_names") val authors: List<String> = emptyList(),
    val rating: Double? = null,
    @SerialName("ratings_count") val ratings: Int = 0,
    val slug: String? = null
)

@Serializable
private class Found(val search: Results? = null)

@Serializable
private class Results(val error: String? = null, val results: Hits? = null)

@Serializable
private class Hits(val hits: List<Hit> = emptyList())

@Serializable
private class Hit(val document: HardcoverBook)
