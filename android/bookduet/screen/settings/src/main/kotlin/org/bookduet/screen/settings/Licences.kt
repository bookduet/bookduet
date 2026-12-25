package org.bookduet.screen.settings

import com.mikepenz.aboutlibraries.Libs

/** Something the app contains that others made, and the licences it comes under. */
data class Component(val id: String, val name: String, val author: String?, val licences: List<Licence>)

data class Licence(val name: String, val text: String)

/**
 * The components in the list the build writes (`R.raw.aboutlibraries` of the app), by name.
 *
 * A library and its variant for Android are two entries that look the same; only the first is kept.
 */
fun componentsOf(json: String): List<Component> = Libs.Builder().withJson(json).build().libraries
    .map { library ->
        Component(
            id = library.uniqueId,
            name = library.name,
            author = library.developers.firstNotNullOfOrNull { it.name?.ifBlank { null } }
                ?: library.organization?.name?.ifBlank { null },
            licences = library.licenses.map { Licence(it.name, it.licenseContent.orEmpty()) },
        )
    }
    .sortedBy { it.id }
    .distinctBy { it.copy(id = "") }
    .sortedBy { it.name.lowercase() }
