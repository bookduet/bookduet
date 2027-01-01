package org.bookduet.player

import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.ListenChoices
import org.bookduet.library.Narrated.State
import org.bookduet.library.SaidWord
import org.bookduet.library.Voice
import org.bookduet.player.text.OneWord
import org.bookduet.player.text.Sentence
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServerWordsTest {
    private val listener = Listener()
    private val teacher = TestTeacher().also { listener.server.teacher = it }
    private val anna = Voice.Server("home", "anna")

    @After
    fun close() = listener.close()

    private fun states(work: Long) = waitFor { listener.narrations.of(work).first() }!!.chapters.map { it.state }

    private fun save(work: Long, vararg chapters: Int) {
        waitFor { listener.narrations.save(work, chapters.toList()) }
        soon("the chapters") { chapters.all { states(work)[it] == State.Saved } }
        listener.server.said.clear()
    }

    @Test
    fun `only a server that knows how can learn a word`() {
        assertThat(waitFor { listener.words.canLearn(anna) }).isTrue()
        assertThat(waitFor { listener.words.canLearn(Voice.Phone) }).isFalse()
        assertThat(waitFor { listener.words.canLearn(Voice.Server("gone", "anna")) }).isFalse()
        listener.server.teacher = null
        assertThat(waitFor { listener.words.canLearn(anna) }).isFalse()
    }

    @Test
    fun `a word is heard in its own sentence, and the book has one name in every question`() {
        val work = listener.book(listener.chapters())
        assertThat(waitFor { listener.words.of(work, anna, "Sentence") })
            .isEqualTo(SaidWord("Sentence", listOf("SENTENCE")))
        val place = checkNotNull(waitFor { listener.sentenceOf(work, "Sentence 2-3.") }.at)
        waitFor { listener.words.hear(work, anna, "Sentence", "SENTENCE", place) }
        // A place that says nothing, and a word that is nowhere.
        waitFor { listener.words.hear(work, anna, "2-4", "two", "?") }
        waitFor { listener.words.hear(work, anna, "nowhere", "somewhere", place) }
        assertThat(teacher.tried.map { it.first() }).containsExactly("Sentence 2-3.", "Sentence 2-4.", "nowhere")
            .inOrder()

        waitFor { listener.words.change(work, anna, "Sentence", "SENTENCE", inAll = false) }
        save(work, 0)
        val names = teacher.tried.map { it.last() } + teacher.kept.single().last() + listener.server.named
        assertThat(names.distinct()).hasSize(1)
    }

    @Test
    fun `what is on the phone with that word comes anew, and nothing else`() {
        val work = listener.book(listener.chapters())
        val other = listener.book(listener.chapters("Phrase"), title = "Other")
        save(work, 0, 1)
        save(other, 0)
        waitFor { listener.words.change(work, anna, "1-3", "one three", inAll = false) }
        soon("the sentence") { listener.server.said.map { it.second } == listOf("Sentence 1-3.") }
        soon("the chapter") { states(work) == listOf(State.Saved, State.Saved, State.OnServer()) }
        assertThat(states(other).first()).isEqualTo(State.Saved)

        listener.server.said.clear()
        waitFor { listener.words.change(work, anna, "1-4", "one four", inAll = true) }
        assertThat(teacher.kept.last()).containsExactly("1-4", "one four", null).inOrder()
        soon("both") { listener.server.said.map { it.second }.toSet() == setOf("Sentence 1-4.", "Phrase 1-4.") }
        soon("both chapters") { states(work).first() == State.Saved && states(other).first() == State.Saved }
    }

    @Test
    fun `all of its paragraph comes anew, which is read in one go`() {
        val work = listener.book(listener.paragraph("One. Two. Three."))
        save(work, 0)
        waitFor { listener.words.change(work, anna, "Two", "Too", inAll = false) }
        soon("the paragraph") { listener.server.said.map { it.second } == listOf("One.", "Two.", "Three.") }
        soon("the chapter") { states(work).single() == State.Saved }

        // What was there before paragraphs counted is thrown away only where the word is.
        val files = File(listener.context.filesDir, "voices/$work").walk().filter { it.isFile }.toList()
        files.zip(listOf("One.", "Two.", "Three.")).forEach { (file, text) ->
            file.renameTo(file.resolveSibling(SavedSentences.nameOf(text)))
        }
        listener.server.said.clear()
        waitFor { listener.words.change(work, anna, "Two", "Two", inAll = false) }
        soon("the sentence") { listener.server.said.map { it.second } == listOf("Two.") }
        soon("the chapter") { states(work).single() == State.Saved }
    }

    @Test
    fun `a chapter from before its sentences were taken apart otherwise comes anew too`() {
        val work = listener.book(listener.paragraph("Mr. Holmes came. He sat."))
        save(work, 0)
        val files = File(listener.context.filesDir, "voices/$work").walk().filter { it.isFile }.toList()
        files.forEach { it.delete() }
        listOf("Mr.", "Holmes came.", "He sat.")
            .forEach { files[0].resolveSibling(SavedSentences.nameOf(it)).writeBytes(silence(millis = 100)) }
        // Nobody has looked at the book since.
        waitFor { listener.words.change(work, anna, "sat", "sad", inAll = false) }
        soon("both") { listener.server.said.map { it.second } == listOf("Mr. Holmes came.", "He sat.") }
        soon("the chapter") { states(work).single() == State.Saved }
    }

    @Test
    fun `a chapter on its way comes with the word as it is said now`() {
        val work = listener.book(listener.chapters())
        listener.server.slow = "Sentence 1-4."
        waitFor { listener.narrations.save(work, listOf(0)) }
        soon("the first sentences") { listener.server.isStuck }
        assertThat(listener.server.said.map { it.second })
            .containsExactly("Chapter 1", "Sentence 1-2.", "Sentence 1-3.").inOrder()
        listener.server.said.clear()
        // The one that is stuck stays so, and the one that comes after it doesn't get stuck.
        teacher.onCorrect = { listener.server.slow = null }
        waitFor { listener.words.change(work, anna, "1-3", "one three", inAll = false) }
        soon("the chapter") { states(work).first() == State.Saved }
        assertThat(listener.server.said.map { it.second })
            .containsExactly("Sentence 1-3.", "Sentence 1-4.", "Sentence 1-5.").inOrder()
    }

    @Test
    fun `what other voices have read comes anew with them, unless they can't learn`() {
        listener.server.voices = mapOf("anna" to "Анна", "dmitry" to "Дмитрий", "2:irina" to "Irina")
        val work = listener.book(listener.chapters())
        listOf("dmitry", "2:irina", "anna").forEach { voice ->
            waitFor { listener.settings.set(ListenChoices.voiceOf(work), Voice.Server("home", voice)) }
            save(work, 0)
        }
        waitFor { listener.words.change(work, anna, "1-3", "one three", inAll = false) }
        soon("both") { listener.server.said.toSet() == setOf("anna" to "Sentence 1-3.", "dmitry" to "Sentence 1-3.") }
        listener.hear(200)
        listOf("dmitry", "2:irina", "anna").forEach { voice ->
            waitFor { listener.settings.set(ListenChoices.voiceOf(work), Voice.Server("home", voice)) }
            soon(voice) { states(work).first() == State.Saved }
        }
        assertThat(listener.server.said).hasSize(2)
    }

    @Test
    fun `what the server knows the phone knows too, also when nobody waits for it any more`() {
        val work = listener.book(listener.chapters())
        save(work, 0)
        val told = CompletableDeferred<Unit>()
        teacher.onCorrect = { told.await() }
        val reader = listener.scope.launch { listener.words.change(work, anna, "1-3", "one three", inAll = false) }
        soon("the server") { teacher.kept.isNotEmpty() }
        reader.cancel()
        told.complete(Unit)
        soon("the sentence") { listener.server.said.map { it.second } == listOf("Sentence 1-3.") }
    }

    @Test
    fun `a sentence in the middle of which the book was paused is said anew too`() {
        val work = listener.book(listener.chapters(), source = "phone")
        listener.player.play(work, anna)
        soon("the first sentence") {
            listener.hear(20)
            "anna" to "Chapter 1" in listener.server.said && listener.now?.sentence != null
        }
        listener.player.pause()
        listener.hear(100)
        // On a busy machine it is another one by now. They are said in their order.
        val heard = listener.server.said[listener.player.deck.piece]
        waitFor { listener.words.change(work, anna, "Chapter", "Part", inAll = false) }
        soon("that one again") {
            listener.hear(20)
            listener.server.said.count { it == heard } == 2
        }
    }

    @Test
    fun `what is being heard is said anew`() {
        val work = listener.book(listener.chapters(), source = "phone")
        listener.player.play(work, anna)
        soon("some sentences ahead") {
            listener.hear(20)
            "anna" to "Sentence 1-4." in listener.server.said
        }
        waitFor { listener.words.change(work, anna, "Sentence", "Phrase", inAll = false) }
        soon("one of them again") {
            listener.hear(20)
            listener.server.said.run { toSet().size < size }
        }
        assertThat(listener.now!!.problem).isNull()
    }

    @Test
    fun `a word is found as the server finds it`() {
        fun has(word: String, text: String) = Sentence(text, null, null) in OneWord(word)
        assertThat(has("Белеве", "Живёт в БЕЛЕВЕ.")).isTrue()
        assertThat(has("Белев", "Живёт в Белеве.")).isFalse()
        assertThat(has("Анна Сергеевна", "Анна  Сергеевна вошла.")).isTrue()
        assertThat(has("лица", "лица\u0301 не видно")).isFalse()
        assertThat(has("йод", "пахнет и\u0306од")).isTrue()
        assertThat(has("C.S.", "by C.S. Lewis")).isTrue()
        assertThat(has("C.S.", "by CxSx Lewis")).isFalse()
        assertThat(has("Don", "I don't know. I don’t.")).isFalse()
        assertThat(has("Don", "It is Don's.")).isTrue()
        assertThat(has("D'Artagnan", "And D’Artagnan came.")).isTrue()
    }
}
