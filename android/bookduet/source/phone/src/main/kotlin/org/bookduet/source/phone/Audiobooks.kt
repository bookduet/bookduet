package org.bookduet.source.phone

import org.bookduet.store.FolderFile

/** An audio file in a folder. [disc] is the folder of its own it is in, when the book has one for each disc. */
internal class Track(val file: FolderFile, val info: Info, val disc: String = "") {
    val name = nameWithoutEnding(file.name)
    val format = formatOf(file.name).orEmpty()

    /** The same for "Part 1" and "Part 12". */
    val withoutNumbers = plain(name)
}

/**
 * Files that are one audiobook, in order. [album] is what they have in common, when they say it, and [apart] is what no
 * other audiobook in the folder has.
 */
internal class Audiobook(val tracks: List<Track>, val album: String?, val apart: String)

/** Folders such as "CD1", "Disc 2" and "Часть 3": what is in them belongs to the folder around them. */
internal fun isDisc(name: String) = Disc.matches(name.trim())

private val Disc = Regex("(?iu)(cd|dvd|disc|disk|part|диск|часть)[ _.-]*\\d+")

/**
 * Which files of one folder are one book: those of the same album. Files that don't say are one book when the folder
 * is only theirs, or when they are called the same but for a number. In the folder the reader picked, [isPicked],
 * which has any books, only the latter. An M4B is a whole book by itself, unless its name says otherwise.
 */
internal fun audiobooksIn(tracks: List<Track>, isPicked: Boolean): List<Audiobook> =
    tracks.sortedWith(compareBy<Track, String>(Naturally) { it.disc }.thenBy(Naturally) { it.name })
        .groupBy { it.format }.flatMap { (format, same) ->
            val albums = same.mapNotNull { it.info.album }.distinctBy(::plainAlbum)
            same.groupBy { track ->
                val album = track.info.album ?: albums.singleOrNull()
                when {
                    track.format == "m4b" -> "${album?.let(::plainAlbum)} ${track.withoutNumbers}"
                    album != null -> plainAlbum(album)
                    isPicked -> track.withoutNumbers
                    else -> ""
                }
            }.map { (apart, its) ->
                Audiobook(its, its.firstNotNullOfOrNull { track -> track.info.album }, "$format $apart")
            }
        }

private fun plain(text: String) = text.lowercase().filter { it.isLetter() }

/** "Метро 2033" and "Метро 2034" are two books, "Dune (Disc 1)" and "Dune, CD 2" are one. */
private fun plainAlbum(album: String) = album.replace(DiscOf, "").lowercase().filter { it.isLetterOrDigit() }

/** "CD 2", "Disc 2 of 3", "диск 2 из 3". */
private val DiscOf = Regex("(?iu)(?<!\\p{L})(cd|dvd|disc|disk|диск)[ _.-]*\\d+(\\s*(of|из|/)\\s*\\d+)?")
