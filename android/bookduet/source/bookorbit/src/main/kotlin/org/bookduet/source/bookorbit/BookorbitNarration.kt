package org.bookduet.source.bookorbit

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.bookduet.sources.Narration
import org.bookduet.sources.Narration.Chapter
import org.bookduet.sources.Narration.Voice
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Web

/**
 * The server reads a piece of text with a voice; the app asks for a chapter piece by piece and keeps what is made in
 * [folder]. A chapter's number is that of its first file in the EPUB.
 */
class BookorbitNarration internal constructor(private val web: Web, private val folder: File) : Narration {

    override suspend fun voices(language: String): List<Voice> =
        web.get<List<ServerVoice>>("tts/voices").filter { it.language.ifEmpty { it.locale }.startsWith(language) }
            .map { Voice("${it.providerId}:${it.id}", it.name, it.language, it.providerName.ifEmpty { null }) }

    override suspend fun chapters(key: String, voice: String): List<Chapter> {
        val chapters = contents(key, epub(key)).chapters()
        return withContext(Dispatchers.IO) {
            chapters.map { (files, title) ->
                val made = file(key, voice, files.first).exists()
                Chapter(files.first, title, minutes = null, made = if (made) 1.0 else 0.0)
            }
        }
    }

    override fun make(key: String, voice: String, chapter: Int): Flow<Double> = flow {
        val file = file(key, voice, chapter)
        if (!file.exists()) {
            val book = epub(key)
            val files = contents(key, book).chapters().find { it.first.first == chapter }?.first ?: chapter..chapter
            val pieces = pieces(
                files.flatMap { web.get<ChapterText>("tts/text/$book/$it").sentences }.map { it.text }
            )
            if (pieces.isEmpty()) throw SourceProblem.NotFound()
            val part = File(file.path + ".part")
            part.parentFile?.mkdirs()
            part.delete()
            pieces.forEachIndexed { number, piece ->
                emit(number.toDouble() / pieces.size)
                part.appendBytes(speak(piece, voice))
            }
            part.renameTo(file)
        }
        emit(1.0)
    }.flowOn(Dispatchers.IO)

    override suspend fun open(key: String, voice: String, chapter: Int): Opened {
        val file = file(key, voice, chapter)
        if (!withContext(Dispatchers.IO) { file.exists() }) throw SourceProblem.NotFound()
        return Opened.Here(file.path)
    }

    private suspend fun epub(key: String): Int =
        web.get<Detail>("books/$key").files.find { it.format == "epub" }?.id ?: throw SourceProblem.NotFound()

    private suspend fun contents(key: String, book: Int): Contents = web.get("epub/$key/info", "fileId" to book)

    private suspend fun speak(text: String, voice: String): ByteArray {
        val (provider, id) = voice.split(':', limit = 2)
        return web.bytes("tts/synthesize", Web.Json.encodeToString(Speech(text, id, provider)))
    }

    private fun file(key: String, voice: String, chapter: Int): File {
        // The name of a voice is the server's, and may be anything.
        val hash = MessageDigest.getInstance("SHA-256").digest(voice.toByteArray()).toHexString().take(HashLength)
        return folder.resolve("${key.toInt()}/$hash/$chapter.mp3")
    }

    internal companion object {
        /** The server takes 5,000 letters at a time. Less shows sooner how far it is. */
        private const val Longest = 2000
        private const val HashLength = 16

        /** [sentences] put together, none cut unless it is too long by itself. */
        fun pieces(sentences: List<String>, longest: Int = Longest): List<String> =
            sentences.map { it.trim() }.filter { it.isNotEmpty() }.flatMap { it.chunked(longest) }
                .fold(mutableListOf<String>()) { pieces, sentence ->
                    val last = pieces.lastOrNull()
                    if (last != null &&
                        last.length + sentence.length < longest
                    ) pieces[pieces.lastIndex] = "$last $sentence"
                    else pieces += sentence
                    pieces
                }
    }
}
