package org.bookduet.player

import dev.zacsweers.metro.Inject
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bookduet.player.text.OneWord
import org.bookduet.sources.SourceProblem

/** Throws away what the phone has of a word that a server says otherwise now, and brings it again. */
@Inject
internal class SaidAnew(
    private val looked: LookedAt,
    private val sentences: SavedSentences,
    private val bringing: Bringing,
    private val narrations: ServerNarrations
) {
    /** All voices of [source] have learnt the [word]. A chapter that was here, or on its way, will be here again. */
    suspend fun bring(work: Long, source: String, word: String) = withContext(Dispatchers.IO) {
        val read = looked.asideOf(work) ?: return@withContext
        val one = OneWord(word)
        val changed = read.text.chapters.map { chapter ->
            val with = chapter.sentences.filter { it in one }.map { it.text }.toSet()
            // The voice may read all of the paragraph in one go.
            chapter.placed().filter { it.paragraph.any(with::contains) }.flatMap { sentence ->
                val names = FileNames(sentence)
                listOfNotNull(names.own, names.older.takeIf { sentence.text in with })
            }
        }
        for (narrating in looked.voicesOf(work, source)) if (canLearn(narrating)) bring(narrating, read, changed)
    }

    private suspend fun canLearn(narrating: Narrating) = try {
        sentences.narration(narrating.source).corrections(narrating.voice) != null
    } catch (_: SourceProblem) {
        false
    }

    private suspend fun bring(narrating: Narrating, read: LookedAt.Read, changed: List<List<String>>) {
        val reading = sentences.of(narrating)
        val before = reading.names()
        val wanted = reading.wishes.now()
        val again = changed.indices.filter { index ->
            val chapter = read.text.chapters[index]
            changed[index].isNotEmpty() && (
                ChapterOf(read.copy.id, index) in wanted || before.haveAll(chapter.names()) ||
                    before.partsBefore(chapter) != null
                )
        }
        // One that is on its way is past the word perhaps, or is just being told it as it was.
        bringing.end { task ->
            task.narrating == narrating && task.chapter.copy == read.copy.id &&
                changed[task.chapter.number].isNotEmpty()
        }
        reading.forget(changed.flatten().toSet())
        try {
            if (again.isNotEmpty()) narrations.save(narrating, read, again)
        } catch (_: IOException) {
            // The phone is full. What is missing is said when it is listened to.
        }
    }
}
