package org.bookduet.source.phone

import kotlinx.serialization.Serializable

/** What a file says of itself. */
@Serializable
internal data class Info(
    val title: String? = null,
    val author: String? = null,
    val series: String? = null,
    val seriesNumber: Double? = null,
    val language: String? = null,
    val about: String? = null,
    val genres: List<String> = emptyList(),
    val pages: Int? = null,
    val year: Int? = null,
    val isbn: String? = null,
    val narrator: String? = null,
    val album: String? = null,
    val millis: Long? = null,
    val isFilm: Boolean = false
)

/** With the picture still in it, as it was found. */
internal class Found(val info: Info, val picture: ByteArray? = null)
