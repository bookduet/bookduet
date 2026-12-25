package org.bookduet.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.extractor.metadata.Chapter
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import dev.zacsweers.metro.Inject
import java.io.File
import java.time.Clock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.bookduet.sources.Opened
import org.bookduet.sources.Sources
import org.bookduet.sources.open
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Copy

/** An audiobook, in one file or in several. */
internal class Recording(override val line: Line, private val files: List<Opened>) : Reel {
    override val ahead = 2

    override suspend fun open(piece: Int): Opened = files[piece]
}

/** What a file says of itself. */
@Serializable
internal data class Measured(val millis: Long?, val title: String? = null, val chapters: List<Chapter> = emptyList()) {
    @Serializable
    data class Chapter(val title: String?, val at: Long)
}

/** Opens audiobooks: where their files are, how long each lasts and where the chapters start. */
@Inject
internal class Recordings(
    private val context: Context,
    private val http: OkHttpClient,
    private val sources: Sources,
    private val answers: Answers,
    private val clock: Clock
) {
    suspend fun open(copy: Copy): Recording {
        val parts = partsOf(sources.open(copy))
        val measured = remembered(copy, parts.size) ?: measure(parts).also { remember(copy, it) }
        val guess = (copy.minutes ?: MinutesUnknown) * MillisPerMinute / parts.size.coerceAtLeast(1)
        return Recording(lineOf(measured, guess), parts.map { it.from })
    }

    /** A book that was saved in parts is a folder. */
    private fun partsOf(opened: Opened): List<Opened.Part> = when (opened) {
        is Opened.Parts -> opened.parts
        is Opened.There -> listOf(Opened.Part(opened, null, null))
        is Opened.Here -> File(opened.address).takeIf { it.isDirectory }?.listFiles()?.sortedBy { it.name }
            ?.map { Opened.Part(Opened.Here(it.path), null, null) } ?: listOf(Opened.Part(opened, null, null))
    }

    private suspend fun measure(parts: List<Opened.Part>): List<Measured> = coroutineScope {
        val turns = Semaphore(AtOnce)
        parts.map { part ->
            async {
                // The source knows what is in a book of parts. What is in one file only the file knows.
                if (parts.size > 1 && part.millis != null) {
                    Measured(part.millis, part.title)
                } else {
                    turns.withPermit { measure(part.from) }.let { it.copy(title = part.title ?: it.title) }
                }
            }
        }.awaitAll()
    }

    @OptIn(UnstableApi::class)
    private suspend fun measure(file: Opened): Measured =
        MetadataRetriever.Builder(context, itemOf(0)).setMediaSourceFactory(soundsOf(context, http) { file }).build()
            .use { asked ->
                val tracks = asked.retrieveTrackGroups().await().metadata()
                val micros = asked.retrieveDurationUs().await()
                val title = MediaMetadata.Builder().populateFromMetadata(tracks).build().title
                Measured(micros.takeIf { it > 0 }?.div(MicrosPerMilli), title?.toString(), chaptersOf(tracks))
            }

    /** Once a file is measured it needn't be read again before the voice starts, nor asked for over the network. */
    private suspend fun remembered(copy: Copy, parts: Int): List<Measured>? =
        answers.to(copy.question()).first()?.let { Json.decodeFromString<List<Measured>>(it.body) }
            ?.takeIf { it.size == parts }

    private suspend fun remember(copy: Copy, measured: List<Measured>) =
        answers.put(Answer(copy.question(), Json.encodeToString(measured), clock.millis()))

    private fun Copy.question() = "audio?$id?$bytes"

    private companion object {
        const val AtOnce = 4
        const val MinutesUnknown = 60
        const val MillisPerMinute = 60_000L
        const val MicrosPerMilli = 1_000L
    }
}

/** A part is a chapter, unless there are chapters in it. */
internal fun lineOf(parts: List<Measured>, guess: Long): Line {
    val lengths = parts.map { it.millis ?: guess }
    val starts = lengths.runningFold(0L, Long::plus)
    // Often every part has the title of the book.
    val told = parts.map { it.title }.distinct().size > 1
    val chapters = parts.flatMapIndexed { index, part ->
        when {
            part.chapters.isNotEmpty() -> part.chapters.map { Line.Chapter(it.title, starts[index] + it.at) }
            parts.size == 1 -> emptyList()
            else -> listOf(Line.Chapter(part.title.takeIf { told }, starts[index]))
        }
    }
    return Line(lengths, chapters)
}

@OptIn(UnstableApi::class)
private fun TrackGroupArray.metadata(): Metadata = Metadata(
    (0 until length).flatMap { group -> (0 until get(group).length).mapNotNull { get(group).getFormat(it).metadata } }
        .flatMap { data -> (0 until data.length()).map(data::get) }
)

@OptIn(UnstableApi::class)
private fun chaptersOf(data: Metadata): List<Measured.Chapter> {
    val all = (0 until data.length()).map(data::get)
    val marked = all.filterIsInstance<Chapter>().filterNot { it.isHidden }
        .map { Measured.Chapter(it.title?.value, it.startTimeMs) }
    val written = all.filterIsInstance<VorbisComment>().associate { it.key.uppercase() to it.value }
    return (
        marked + written.mapNotNull { (key, value) ->
            val at = value.takeIf { OggChapter.matches(key) }?.let(::millisOf) ?: return@mapNotNull null
            Measured.Chapter(written["${key}NAME"], at)
        }
        ).sortedBy { it.at }
}

/** CHAPTER001=01:02:03.500, and its title in CHAPTER001NAME, as Ogg and FLAC files have it. */
private val OggChapter = Regex("CHAPTER\\d+")

private fun millisOf(time: String): Long? {
    val parts = time.trim().split(':').map { it.toDoubleOrNull() ?: return null }
    return (parts.fold(0.0) { sum, part -> sum * SecondsPerMinute + part } * MillisPerSecond).toLong()
}

private const val SecondsPerMinute = 60
private const val MillisPerSecond = 1_000
