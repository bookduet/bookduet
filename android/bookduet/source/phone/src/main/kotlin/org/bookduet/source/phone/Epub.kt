package org.bookduet.source.phone

import android.net.Uri
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.bookduet.store.Refused.Why

private val Root = "/".toPath()
private val Container = "/META-INF/container.xml".toPath()
private val Encryption = "/META-INF/encryption.xml".toPath()
private val Rights = "/META-INF/rights.xml".toPath()
private val Licence = "/META-INF/license.lcpl".toPath()

/** Fonts that are only scrambled: the reader's page undoes it. Anything else is a lock. */
private val Scrambled = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")
private const val Adobe = "ns.adobe.com/adept"

/** No picture or package of an honest book comes near it. */
private const val MostBytes = 32 * 1024 * 1024L

internal fun readEpub(bytes: Bytes): Found {
    val zip = bytes.unzipped()
    val at = packageIn(zip) ?: damaged()
    val book = packageOf(zip.bytes(at) ?: damaged())
    lockOn(zip)?.let { throw Unreadable(it, book.info.title, book.info.author) }
    fun fileOf(id: String?) = book.files[id]?.let { at.parent!!.resolve(Uri.decode(it.address), normalize = true) }
    val text = book.pages.sumOf { page -> fileOf(page)?.let { zip.metadataOrNull(it)?.size } ?: 0 }
    val cover = book.files.values.find { "cover-image" in it.what }?.id
        ?: book.cover?.takeIf { it in book.files }
        // Books made in haste only call it so.
        ?: book.files.values.find { it.type.startsWith("image/") && "cover" in (it.id + it.address).lowercase() }?.id
    return Found(book.info.copy(pages = pagesOf(text, book.info.title.orEmpty())), fileOf(cover)?.let(zip::bytes))
}

private fun packageIn(zip: FileSystem): Path? {
    var found: Path? = null
    xmlOf((zip.bytes(Container) ?: return null).inputStream()).elements {
        if (name == "rootfile") found = of("full-path")?.let { Root / it }
        found == null
    }
    return found
}

private fun lockOn(zip: FileSystem): Why? {
    val rights = zip.bytes(Rights)
    val lock = zip.bytes(Encryption)?.takeIf { file ->
        var locked = false
        xmlOf(file.inputStream()).elements {
            if (name == "EncryptionMethod" && of("Algorithm") !in Scrambled) locked = true
            !locked
        }
        locked
    }
    return when {
        rights == null && lock == null && !zip.exists(Licence) -> null
        listOfNotNull(rights, lock).any { Adobe in it.decodeToString() } -> Why.ProtectedByAdobe
        else -> Why.Protected
    }
}

/** A file of the book, as its package lists it. */
private class Listed(val id: String, val address: String, val type: String, val what: String)

private class Package(val info: Info, val files: Map<String, Listed>, val pages: List<String>, val cover: String?)

/** Something the package says, and what it says more about that: the role of a person, the number in a series. */
private class Said(
    val what: String,
    val id: String?,
    val text: String,
    val more: MutableMap<String, String> = mutableMapOf()
)

private fun packageOf(file: ByteArray): Package {
    val said = mutableListOf<Said>()
    val old = mutableMapOf<String, String>()
    val refined = mutableListOf<Triple<String, String, String>>()
    val files = mutableMapOf<String, Listed>()
    val pages = mutableListOf<String>()
    xmlOf(file.inputStream()).elements {
        when (name) {
            "title", "creator", "language", "description", "subject", "date", "identifier" -> {
                val what = name
                val id = of("id")
                val role = of("role")
                said += Said(what, id, textInside()).apply { if (role != null) more["role"] = role }
            }
            "meta" -> {
                val property = of("property")
                val about = of("refines")?.removePrefix("#")
                val id = of("id")
                when {
                    property == null -> of("name")?.let { old[it] = of("content").orEmpty() }
                    about != null -> refined += Triple(about, property, textInside())
                    else -> said += Said(property, id, textInside())
                }
            }
            "item" -> of("id")?.let {
                files[it] = Listed(it, of("href").orEmpty(), of("media-type").orEmpty(), of("properties").orEmpty())
            }
            "itemref" -> of("idref")?.let { pages += it }
        }
        true
    }
    val byId = said.associateBy { it.id }
    refined.forEach { (id, property, text) -> byId[id]?.more?.put(property, text) }
    return Package(infoOf(said.filter { it.text.isNotEmpty() }, old), files, pages, old["cover"])
}

private fun infoOf(said: List<Said>, old: Map<String, String>): Info {
    fun all(what: String) = said.filter { it.what == what }
    val people = all("creator")
    val series = all("belongs-to-collection").firstOrNull()
    return Info(
        title = all("title").firstOrNull()?.text,
        author = people.filter { it.more["role"] in setOf(null, "aut") }.ifEmpty { people }
            .joinToString { personOf(it.text) }.ifEmpty { null },
        series = series?.text ?: old["calibre:series"],
        seriesNumber = (series?.more?.get("group-position") ?: old["calibre:series_index"])?.toDoubleOrNull(),
        language = all("language").firstOrNull()?.text,
        about = all("description").firstOrNull()?.let { plainOf(it.text) },
        genres = all("subject").map { it.text }.distinct(),
        year = all("date").firstNotNullOfOrNull { yearOf(it.text) },
        isbn = all("identifier").firstNotNullOfOrNull { isbnOf(it.text) }
    )
}

private fun FileSystem.bytes(path: Path): ByteArray? {
    val size = metadataOrNull(path)?.takeIf { it.isRegularFile }?.size ?: return null
    return if (size > MostBytes) null else read(path) { readByteArray() }
}
