package org.bookduet.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.bookduet.player.text.Sentence
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem

/** What a book is heard from, piece by piece: its files, or a voice that says it. */
internal interface Reel {
    val line: Line

    /** How many pieces to get ready while one is heard. */
    val ahead: Int

    /** Whether the lengths in [line] are guesses, as before a voice has said a sentence. */
    val guessed: Boolean get() = false

    /** How far a server is with the piece that is waited for, from 0 to 1. */
    val made: StateFlow<Double?> get() = Nothing

    /** Says so each time that the pieces after the one that is heard sound otherwise from now on. */
    val changes: Flow<Unit> get() = emptyFlow()

    /** Where the sound of [piece] is. It may take a while: a voice says it first. */
    suspend fun open(piece: Int): Opened

    /** What [piece] says, as a place in the text. Null when nobody knows. */
    fun sentence(piece: Int): Sentence? = null

    /** The copy whose text that is. */
    val textOf: Long? get() = null

    /** The piece that says what is at [place] in the text. */
    fun pieceAt(place: String): Int? = null

    fun close() = Unit

    private companion object {
        val Nothing = MutableStateFlow<Double?>(null)
    }
}

/** Why a piece can't be heard, on its way through the player, which only knows failures of files. */
internal class NotHeard(val problem: SourceProblem) : IOException(problem)

/** Finds the sound of a [Reel] when the player asks for it, on a thread of the player's own. */
@OptIn(UnstableApi::class)
internal fun soundsOf(context: Context, http: OkHttpClient, open: suspend (Int) -> Opened): MediaSource.Factory {
    val files = DefaultDataSource.Factory(context, OkHttpDataSource.Factory(http))
    val pieces = ResolvingDataSource.Factory(files) { asked ->
        try {
            runBlocking { open(asked.uri.schemeSpecificPart.toInt()) }.let(asked::at)
        } catch (problem: SourceProblem) {
            throw NotHeard(problem)
        } catch (_: InterruptedException) {
            throw InterruptedIOException()
        }
    }
    // Without this a file that doesn't say how long it is, such as an AAC, can't be skipped through.
    return DefaultMediaSourceFactory(pieces, DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true))
}

@OptIn(UnstableApi::class)
private fun DataSpec.at(opened: Opened): DataSpec = when (opened) {
    is Opened.Here -> withUri(opened.uri())
    is Opened.There ->
        withUri(Uri.parse(opened.address.toString())).withAdditionalHeaders(opened.headers.associate { it })
    is Opened.Parts -> error("Parts in parts")
}

private fun Opened.Here.uri(): Uri = if (address.startsWith("/")) Uri.fromFile(File(address)) else Uri.parse(address)

internal fun itemOf(piece: Int): MediaItem = MediaItem.Builder().setMediaId("$piece").setUri("piece:$piece").build()
