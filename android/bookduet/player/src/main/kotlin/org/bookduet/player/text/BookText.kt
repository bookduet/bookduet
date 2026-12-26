package org.bookduet.player.text

import java.util.Locale
import org.bookduet.library.shortLanguage

/** One sentence of a book. [at] is where it starts and [range] all of it, as the reader's page writes places. */
internal data class Sentence(val text: String, val at: String?, val range: String?)

internal data class TextChapter(val title: String?, val sentences: List<Sentence>)

/** What a voice reads aloud: the text without notes, pictures and tables of contents. */
internal data class BookText(val language: Locale?, val chapters: List<TextChapter>)

/** Of a language as a source or a file writes it. */
internal fun localeOf(language: String): Locale = Locale.forLanguageTag(shortLanguage(language))

/** Puts sentences into chapters as they come. [most] of them are enough. */
internal class ChapterMaker(private val most: Int = Int.MAX_VALUE) {
    private class Chapter(var title: String?, val sentences: MutableList<Sentence> = mutableListOf()) {
        var saysMore = false
    }

    private val chapters = mutableListOf(Chapter(null))
    private var heading: MutableList<String>? = null
    private var said = 0
    val isFull get() = said >= most

    fun say(sentence: Sentence) {
        said++
        chapters.last().sentences += sentence
        heading?.add(sentence.text) ?: run { chapters.last().saysMore = true }
    }

    /** What is said until [headingEnds] is the title of a new chapter. */
    fun headingStarts() {
        start(null)
        heading = mutableListOf()
    }

    fun headingEnds() {
        chapters.last().title = heading?.joinToString(". ") { it.trimEnd('.') }?.ifEmpty { null }
        heading = null
    }

    fun start(title: String?) {
        chapters += Chapter(title)
    }

    /** "Part one" above "Chapter 1" is read with it, not as a chapter of three seconds. */
    fun all(): List<TextChapter> {
        val before = mutableListOf<Sentence>()
        return chapters.filter { it.sentences.isNotEmpty() }.let { all ->
            all.mapIndexedNotNull { index, chapter ->
                if (!chapter.saysMore && index < all.lastIndex) {
                    before += chapter.sentences
                    return@mapIndexedNotNull null
                }
                TextChapter(chapter.title, before + chapter.sentences).also { before.clear() }
            }
        }
    }
}
