package org.bookduet.screen.reader

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.bookduet.library.Voice
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow.Stage
import org.bookduet.screen.reader.page.Bounds
import org.bookduet.screen.reader.page.FromPage
import org.bookduet.sources.SourceProblem
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SaidWrongTest {
    private val reader = OneReader()
    private val kept = ViewModelStore()
    private val work = reader.book("town.fb2")
    private lateinit var model: ReaderModel
    private val wrong get() = model.saidWrong
    private val asked get() = reader.saidWords.asked
    private val place = TestPage.cfi(0.003)

    @Before
    fun read() {
        model = ReaderModel(To.Read(work), false, reader.tools())
        kept.put("model", model)
        reader.show(model.book, wide = false)
        soon("the page") { model.now.value.let { it.stage == Stage.Open && it.spot != null } }
    }

    @After
    fun close() {
        kept.clear()
        reader.close()
    }

    private fun hears(voice: Voice? = Voice.Server("home", "anna"), paused: Boolean = false) {
        reader.voice.by = voice
        reader.voice.says(work, TestPage.cfi(0.0))
        soon("the voice") { model.book.voice.isOn.value }
        if (!paused) return
        reader.voice.says(work, TestPage.cfi(0.0), paused = true)
        soon("the pause") { model.book.voice.playing.value?.paused == true }
    }

    private fun select(word: String) = reader.page.say(FromPage.Selected(place, word, Bounds(0.0, 0.0, 0.0, 0.0)))

    private fun correct(word: String = "Белеве,") {
        select(word)
        soon("the offer") { wrong.offered != null }
        model.correct()
    }

    @Test
    fun `a word is corrected, and the book goes on with its sentence`() {
        hears()
        correct()
        reader.page.say(FromPage.Unselected)
        soon("the page alone") { model.selected == null && wrong.offered == null }
        soon("the readings") { wrong.asked?.known?.others == listOf("one", "other") }
        assertThat(reader.voice.asked).containsExactly("pause")
        wrong.hear("one")
        soon("its sound") { "Белеве as one at $place" in asked }
        wrong.keep("one", inAll = false)
        soon("the end") { wrong.asked == null }
        assertThat(asked).containsExactly("Белеве?", "Белеве as one at $place", "Белеве is one").inOrder()
        soon("the voice") { reader.voice.asked.toList() == listOf("pause", "from $place 0.003") }
    }

    @Test
    fun `a voice that paused stays so`() {
        hears(paused = true)
        correct()
        soon("the readings") { wrong.asked?.known != null }
        wrong.keep("other", inAll = true)
        soon("the end") { wrong.asked == null }
        assertThat(asked.last()).isEqualTo("Белеве is other everywhere")
        correct()
        wrong.leave()
        assertThat(reader.voice.asked).isEmpty()
    }

    @Test
    fun `who leaves it as it was hears the book go on`() {
        hears()
        correct()
        wrong.leave()
        assertThat(wrong.asked).isNull()
        assertThat(reader.voice.asked).containsExactly("pause", "resume").inOrder()
    }

    @Test
    fun `it is offered only for a word that this voice can learn`() {
        select("Белеве")
        soon("the words") { model.selected != null }
        settle()
        assertThat(wrong.offered).isNull()

        hears(Voice.Phone)
        select("Белеву")
        settle()
        assertThat(wrong.offered).isNull()

        hears()
        reader.saidWords.learns = false
        select("Белевом")
        settle()
        assertThat(wrong.offered).isNull()

        reader.saidWords.learns = true
        select("Белевом и ещё много других слов")
        settle()
        assertThat(wrong.offered).isNull()

        select("Белев")
        soon("the offer") { wrong.offered?.word == "Белев" }
        reader.page.say(FromPage.Unselected)
        soon("no offer") { wrong.offered == null }
    }

    @Test
    fun `what goes wrong is told about, and may be tried again`() {
        hears()
        reader.saidWords.problem = SourceProblem.Unreachable("home", null)
        correct()
        soon("the problem") { wrong.asked?.problem == SaidWrong.Problem.NoAnswer }
        assertThat(wrong.asked?.doing).isNull()
        listOf(
            SourceProblem.NotFound() to SaidWrong.Problem.NoVoice,
            SourceProblem.WrongLogin() to SaidWrong.Problem.SignedOut,
            IOException("full") to SaidWrong.Problem.Other
        ).forEach { (problem, said) ->
            reader.saidWords.problem = problem
            wrong.ask()
            soon("$said") { wrong.asked?.problem == said }
        }
        reader.saidWords.problem = null
        wrong.ask()
        soon("the readings") { wrong.asked?.known != null }
        assertThat(wrong.asked?.problem).isNull()

        reader.saidWords.problem = SourceProblem.Broken("500")
        wrong.keep("one", inAll = false)
        soon("the problem") { wrong.asked?.problem == SaidWrong.Problem.Other }
        assertThat(wrong.asked?.known).isNotNull()
        assertThat(wrong.asked?.doing).isNull()
    }

    @Test
    fun `what is being kept can't be disturbed`() {
        hears()
        correct()
        soon("the readings") { wrong.asked?.known != null }
        reader.saidWords.answers = CompletableDeferred()
        wrong.keep("one", inAll = false)
        soon("the question") { asked.last() == "Белеве is one" }
        wrong.hear("other")
        wrong.keep("other", inAll = true)
        assertThat(wrong.asked?.doing).isEqualTo(SaidWrong.Doing.Keeping)
        settle()
        assertThat(reader.voice.asked).containsExactly("pause")
        reader.saidWords.answers.complete(Unit)
        soon("the voice") { reader.voice.asked.toList() == listOf("pause", "from $place 0.003") }
        assertThat(asked).containsExactly("Белеве?", "Белеве is one").inOrder()
    }

    @Test
    fun `another word can be corrected while the one before is still being kept`() {
        hears()
        correct()
        soon("the readings") { wrong.asked?.known != null }
        val first = CompletableDeferred<Unit>()
        reader.saidWords.answers = first
        wrong.keep("one", inAll = false)
        soon("the question") { asked.last() == "Белеве is one" }
        wrong.leave()
        reader.page.say(FromPage.Unselected)
        reader.saidWords.answers = CompletableDeferred(Unit)
        correct("Жиздре")
        first.complete(Unit)
        soon("its readings") { wrong.asked?.known != null }
        settle()
        assertThat(wrong.asked?.word).isEqualTo("Жиздре")
        wrong.leave()
        assertThat(reader.voice.asked).containsExactly("pause", "resume", "pause", "resume").inOrder()
    }

    /** Has the sheet closed while the word is still being kept, until the answer that is returned. */
    private fun keepsWithoutSheet(): CompletableDeferred<Unit> {
        hears()
        correct()
        soon("the readings") { wrong.asked?.known != null }
        val answer = CompletableDeferred<Unit>()
        reader.saidWords.answers = answer
        wrong.keep("one", inAll = false)
        soon("the question") { asked.last() == "Белеве is one" }
        wrong.leave()
        reader.page.say(FromPage.Unselected)
        soon("no offer") { wrong.offered == null }
        return answer
    }

    @Test
    fun `who closes the sheet hears the book go on at once, and it isn't taken back when the word is kept`() {
        val answer = keepsWithoutSheet()
        assertThat(wrong.asked).isNull()
        assertThat(reader.voice.asked).containsExactly("pause", "resume").inOrder()
        answer.complete(Unit)
        settle()
        assertThat(reader.voice.asked).hasSize(2)
        assertThat(wrong.asked).isNull()
    }

    @Test
    fun `no voice starts by itself when the page is gone`() {
        hears()
        correct()
        kept.clear()
        settle()
        assertThat(reader.voice.asked).containsExactly("pause")
    }

    @Test
    fun `a word that wasn't kept is told about, and the reader's pause stays one`() {
        val answer = keepsWithoutSheet()
        reader.voice.says(work, TestPage.cfi(0.0), paused = true)
        reader.saidWords.problem = SourceProblem.Unreachable("home", null)
        answer.complete(Unit)
        soon("the problem") { wrong.asked?.problem == SaidWrong.Problem.NoAnswer }
        wrong.leave()
        assertThat(wrong.asked).isNull()
        assertThat(reader.voice.asked).containsExactly("pause", "resume").inOrder()
    }

    @Test
    fun `a word that wasn't kept can be tried again, and the book goes on after it`() {
        val answer = keepsWithoutSheet()
        reader.saidWords.problem = SourceProblem.Unreachable("home", null)
        answer.complete(Unit)
        soon("the problem") { wrong.asked?.problem == SaidWrong.Problem.NoAnswer }
        reader.saidWords.problem = null
        reader.voice.asked.clear()
        wrong.hear("one")
        soon("its sound") { wrong.asked?.doing == null }
        assertThat(reader.voice.asked).containsExactly("pause")
        wrong.keep("one", inAll = false)
        soon("the voice") { reader.voice.asked.toList() == listOf("pause", "from $place 0.003") }
        assertThat(wrong.asked).isNull()
    }

    @Test
    fun `a word that wasn't kept is told about after the next one, not in its middle`() {
        val answer = keepsWithoutSheet()
        reader.saidWords.answers = CompletableDeferred(Unit)
        correct("Жиздре")
        soon("its readings") { wrong.asked?.known != null }
        reader.saidWords.problem = SourceProblem.Unreachable("home", null)
        answer.complete(Unit)
        settle()
        assertThat(wrong.asked?.word to wrong.asked?.problem).isEqualTo("Жиздре" to null)
        wrong.leave()
        assertThat(wrong.asked?.word to wrong.asked?.problem).isEqualTo("Белеве" to SaidWrong.Problem.NoAnswer)
        assertThat(reader.voice.asked).containsExactly("pause", "resume", "pause").inOrder()
        wrong.leave()
        assertThat(wrong.asked).isNull()
        assertThat(reader.voice.asked).containsExactly("pause", "resume", "pause", "resume").inOrder()
    }

    @Test
    fun `a word is what is selected without the marks around it`() {
        val a = '\u0301'
        assertThat(
            listOf(
                "«Белеве,»", " Анна Сергеевна ", "лица$a.", "C.S.",
                "Бе\u00ADле\u00ADве", "— …", "a b c d e", "a b c d e f", "x".repeat(101)
            ).map(::wordIn)
        ).isEqualTo(listOf("Белеве", "Анна Сергеевна", "лица$a", "C.S", "Белеве", null, "a b c d e", null, null))
    }
}
