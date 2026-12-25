package org.bookduet.source.opds

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import org.bookduet.sources.Facts
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/** OPDS 2.0: JSON, where most things may be one or a list, a word or an object. */
internal object Publications {

    fun feed(text: String, at: HttpUrl): Feed {
        val root = try {
            Web.Json.parseToJsonElement(text) as? JsonObject
        } catch (problem: SerializationException) {
            throw SourceProblem.OtherServer(null, problem)
        }
        val about = root?.get("metadata") as? JsonObject
        if (root == null || about == null || Parts.none { it in root }) throw SourceProblem.OtherServer(null)
        val groups = root["groups"].many().filterIsInstance<JsonObject>()
        val links = root.links(at)
        return Feed(
            about["title"].said().orEmpty(),
            (listOf(root) + groups).flatMap { it["publications"].many() }.filterIsInstance<JsonObject>()
                .mapNotNull { book(it, at) }.distinctBy { it.key },
            root["publications"].many().isNotEmpty(),
            // A group shows the first of a list; the whole of it is behind its link.
            (listOf(root) + groups).flatMap { it["navigation"].many() }.filterIsInstance<JsonObject>()
                .mapNotNull { Link(it, at) }.mapNotNull { it.asStep(it.title) } +
                groups.filter { "publications" in it }.mapNotNull { group ->
                    val title = (group["metadata"] as? JsonObject)?.get("title").said().orEmpty()
                    group.links(at).find { "self" in it.rels }?.asStep(title)
                },
            links.find { "next" in it.rels }?.address,
            links.find { "search" in it.rels }?.let { Search(it.href, it.template) },
            (about["numberOfItems"] as? JsonPrimitive)?.intOrNull
        )
    }

    private fun book(from: JsonObject, at: HttpUrl) = (from["metadata"] as? JsonObject)?.let { about ->
        val series = (about["belongsTo"] as? JsonObject)?.get("series").many().firstOrNull()
        Said(
            about["identifier"].said(),
            about["title"].said().orEmpty(),
            listOf("author", "contributor").firstNotNullOfOrNull { about[it].names().ifEmpty { null } }.orEmpty(),
            from.links(at).filter { link -> link.rels.any(Rel::isFree) }.mapNotNull { link ->
                link.address?.let { Offer(formatOf(link.type, it) ?: return@mapNotNull null, it) }
            },
            Facts.plain(about["description"].said()),
            about["language"].many().firstOrNull().said(),
            Facts.year(about["published"].said()),
            about["subject"].names(),
            series.said(),
            ((series as? JsonObject)?.get("position") as? JsonPrimitive)?.doubleOrNull,
            (about["numberOfPages"] as? JsonPrimitive)?.intOrNull,
            (about["duration"] as? JsonPrimitive)?.doubleOrNull?.let { (it / Minute).toInt() },
            from["images"].many().filterIsInstance<JsonObject>().firstOrNull()?.let { Link(it, at).address }
        ).asFound()
    }

    private class Link(from: JsonObject, at: HttpUrl) {
        val rels = from["rel"].many().mapNotNull { it.said() }
        val type = from["type"].said()
        val title = from["title"].said().orEmpty()
        val template = (from["templated"] as? JsonPrimitive)?.contentOrNull == "true"
        val href = from["href"].said().orEmpty().let { if (template) Atom.absolute(it, at) else it }
        val address = if (template) null else at.resolve(href)

        fun asStep(title: String) = address?.takeIf { type == null || "opds+json" in type || "atom+xml" in type }
            ?.let { Feed.Step(title, it, rels.firstOrNull().orEmpty()) }
    }

    private fun JsonObject.links(at: HttpUrl) = this["links"].many().filterIsInstance<JsonObject>().map { Link(it, at) }

    private fun JsonElement?.many(): List<JsonElement> = when (this) {
        null, JsonNull -> emptyList()
        is JsonArray -> this
        else -> listOf(this)
    }

    private fun JsonElement?.names() = many().mapNotNull { it.said() }

    /** A word, an object's name, or the first of the languages it is said in. */
    private fun JsonElement?.said(): String? = when (this) {
        is JsonPrimitive -> contentOrNull
        is JsonObject -> (this["name"] ?: values.firstOrNull()).said()
        is JsonArray -> firstOrNull().said()
        null -> null
    }

    private val Parts = listOf("navigation", "publications", "groups")
    private const val Minute = 60
}
