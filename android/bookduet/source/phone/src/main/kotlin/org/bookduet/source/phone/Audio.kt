package org.bookduet.source.phone

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.flac.PictureFrame
import androidx.media3.extractor.metadata.id3.ApicFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.io.EOFException

/** How far the length is looked for: more than the pictures at the start of any audiobook. */
private const val MostBytes = 64 * 1024 * 1024L

/** Read with the parts the player reads with, so that what is found here plays. */
@UnstableApi
internal fun readAudio(bytes: Bytes): Found {
    val sound = try {
        soundIn(bytes)
    } catch (_: ParserException) {
        damaged()
    } catch (_: EOFException) {
        damaged()
    } catch (_: IllegalStateException) {
        damaged()
    }
    val tags = sound.tags
    val author = tags["TPE2"] ?: tags["TPE1"]
    return Found(
        Info(
            title = tags["TIT2"],
            author = author?.let(::personOf),
            series = tags["SERIES"] ?: tags["MVNM"],
            seriesNumber = (tags["SERIES-PART"] ?: tags["MVIN"])?.substringBefore('/')?.toDoubleOrNull(),
            language = tags["TLAN"] ?: tags["LANGUAGE"],
            about = tags["DESCRIPTION"]?.let(::plainOf),
            genres = listOfNotNull(tags["TCON"]?.takeUnless { NotGenres.matches(it) }),
            year = yearOf(tags["TDRC"] ?: tags["TYER"] ?: tags["TDRL"]),
            isbn = isbnOf(tags["ISBN"]),
            narrator = tags["NARRATOR"] ?: tags["TCOM"] ?: tags["TPE1"]?.takeIf { it != author },
            album = tags["TALB"]?.takeUnless { NotGenres.matches(it) },
            millis = sound.millis,
            isFilm = sound.isFilm
        ),
        sound.picture
    )
}

private class Sound(val tags: Map<String, String>, val picture: ByteArray?, val millis: Long?, val isFilm: Boolean)

@UnstableApi
private fun soundIn(bytes: Bytes): Sound {
    val reader = Supply(bytes)
    val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true).createExtractors()
    fun inputAt(position: Long) = DefaultExtractorInput(reader.apply { at = position }, position, bytes.size)
    val extractor = extractors.firstOrNull { one ->
        try {
            one.sniff(inputAt(0))
        } catch (_: EOFException) {
            false
        }
    } ?: damaged()
    val heard = Heard()
    extractor.init(heard)
    var input = inputAt(0)
    val jump = PositionHolder()
    // The tags come first and the length is in the head, or found by a look at the end.
    while (!heard.isDone && input.position < MostBytes + jump.position) {
        when (extractor.read(input, jump)) {
            Extractor.RESULT_SEEK -> input = inputAt(jump.position)
            Extractor.RESULT_END_OF_INPUT -> break
        }
    }
    extractor.release()
    if (heard.formats.isEmpty() && !heard.isFilm) damaged()
    return heard.sound()
}

@UnstableApi
private class Supply(private val bytes: Bytes) : DataReader {
    var at = 0L

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val read = bytes.readInto(at, buffer, offset, length)
        if (read < 0) return C.RESULT_END_OF_INPUT
        at += read
        return read
    }
}

/** Takes down what an extractor says of a file, and lets the sound itself go by. */
@UnstableApi
private class Heard : ExtractorOutput {
    val formats = mutableListOf<Format>()
    private var map: SeekMap? = null
    private var ended = false

    var isFilm = false
        private set

    val isDone get() = ended && (isFilm || formats.isNotEmpty()) &&
        map?.durationUs.let { it != null && it != C.TIME_UNSET }

    override fun track(id: Int, type: Int): TrackOutput {
        if (type == C.TRACK_TYPE_VIDEO) isFilm = true
        return if (type !=
            C.TRACK_TYPE_AUDIO
        ) DiscardingTrackOutput() else object : TrackOutput by DiscardingTrackOutput() {
            override fun format(format: Format) {
                formats += format
            }
        }
    }

    override fun endTracks() {
        ended = true
    }

    override fun seekMap(seekMap: SeekMap) {
        map = seekMap
    }

    fun sound(): Sound {
        val all = formats.mapNotNull(Format::metadata).flatMap { it.entries() }
        val picture = all.firstNotNullOfOrNull { (it as? ApicFrame)?.pictureData ?: (it as? PictureFrame)?.pictureData }
        val length = map?.durationUs?.takeIf { it != C.TIME_UNSET && it > 0 }
        return Sound(
            all.mapNotNull(::tagOf).reversed().toMap(),
            picture,
            length?.div(
                C.MICROS_PER_SECOND / C.MILLIS_PER_SECOND
            ),
            isFilm
        )
    }

    private fun Metadata.entries() = List(length(), ::get)
}

/** All kinds of tags by the names of ID3, or by their own when ID3 has none. */
@UnstableApi
private fun tagOf(entry: Metadata.Entry): Pair<String, String>? {
    val (name, text) = when (entry) {
        is TextInformationFrame ->
            (if (entry.id == "TXXX") entry.description.orEmpty() else entry.id) to entry.values.joinToString()
        is InternalFrame -> entry.description to entry.text
        is VorbisComment -> (Vorbis[entry.key.uppercase()] ?: entry.key) to entry.value
        else -> return null
    }
    return text.trim().ifEmpty { null }?.let { name.uppercase() to repaired(it) }
}

private val Vorbis = mapOf(
    "TITLE" to "TIT2",
    "ALBUM" to "TALB",
    "ARTIST" to "TPE1",
    "ALBUMARTIST" to "TPE2",
    "COMPOSER" to "TCOM",
    "GENRE" to "TCON",
    "DATE" to "TDRC"
)

/** What is said of every audiobook says nothing. */
private val NotGenres = Regex("(?iu)audio ?books?|audio|speech|unknown.*|аудиокниг[аи]|other|\\(\\d+\\)")
