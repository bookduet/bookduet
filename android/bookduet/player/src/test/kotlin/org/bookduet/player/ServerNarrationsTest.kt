package org.bookduet.player

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.library.Choices
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.ReadingVoice
import org.bookduet.sources.Ahead
import org.bookduet.sources.Narration
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.store.FoundFile
import org.bookduet.store.SavingState
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServerNarrationsTest {
    private val listener = Listener()
    private val narrations = listener.narrations

    @After
    fun close() = listener.close()

    private fun of(work: Long) = waitFor { narrations.of(work).first() }

    private fun states(work: Long) = of(work)!!.chapters.map { it.state }

    @Test
    fun `chapters are brought one by one, sentence by sentence`() {
        val work = listener.book(listener.chapters())
        assertThat(of(work)!!.voices.map { it.name }).containsExactly("Анна", "Дмитрий").inOrder()
        assertThat(of(work)!!.chapters.map { it.title }).containsExactly("Chapter 1", "Chapter 2", "Chapter 3")
        assertThat(states(work)).containsExactly(State.OnServer(), State.OnServer(), State.OnServer())

        listener.server.slow = "Sentence 2-3."
        waitFor { narrations.save(work, listOf(0, 1, 2)) }
        soon("the first") { states(work) == listOf(State.Saved, State.Coming(0.4), State.Waiting) }
        assertThat(listener.told).isEmpty()

        waitFor { narrations.stop(work, 1) }
        soon("the third") { states(work) == listOf(State.Saved, State.OnServer(), State.Saved) }
        assertThat(listener.awaited.get()).isEqualTo(1)
        soon("word of it") { listener.told == listOf(work) }

        // What came of the second chapter isn't asked for again.
        listener.server.slow = null
        waitFor { narrations.save(work, listOf(1)) }
        soon("the second") { of(work)!!.allSaved }
        assertThat(listener.server.said).containsNoDuplicates()
        assertThat(listener.server.said).hasSize(15)

        waitFor { narrations.remove(work) }
        assertThat(states(work)).containsExactly(State.OnServer(), State.OnServer(), State.OnServer())
    }

    @Test
    fun `what was asked for still comes after the app was closed`() {
        val work = listener.book(listener.chapters())
        val copy = waitFor { listener.database.books().copies(work) }.single().id
        val reading = listener.sentences.of(Narrating("home", work, "anna"))
        reading.wishes.add(ChapterOf(copy, 1))
        // Another copy may have another chapter there.
        reading.wishes.add(ChapterOf(copy + 1, 0))
        // Whoever looks at the book next starts it.
        soon("the second") { states(work) == listOf(State.OnServer(), State.Saved, State.OnServer()) }
        soon("word of it") { listener.told == listOf(work) }
        assertThat(reading.wishes.all()).containsExactly(ChapterOf(copy + 1, 0))
    }

    @Test
    fun `a sentence is asked for with its paragraph, and one from before that is still there`() {
        val work = listener.book(listener.paragraph("One. Two."))
        waitFor { narrations.save(work, listOf(0)) }
        soon("the chapter") { states(work).single() == State.Saved }
        // By then it isn't wanted any more: that is a file too.
        soon("word of it") { listener.told == listOf(work) }
        val both = listOf("One.", "Two.")
        assertThat(listener.server.placed)
            .containsExactly(Narration.Placed("One.", both, 0), Narration.Placed("Two.", both, 1)).inOrder()

        val files = File(listener.context.filesDir, "voices/$work").walk().filter { it.isFile }.toList()
        assertThat(files).hasSize(2)
        files.zip(both).forEach { (file, text) -> file.renameTo(file.resolveSibling(SavedSentences.nameOf(text))) }
        assertThat(states(work)).containsExactly(State.Saved)
        waitFor { narrations.save(work, listOf(0)) }
        assertThat(listener.server.said).hasSize(2)
    }

    @Test
    fun `a chapter that was there before its sentences were taken apart otherwise is completed`() {
        val file = listener.paragraph("He left. Mr. Holmes came. He sat.")
        val work = listener.book(file)
        val folder = File(listener.context.filesDir, "voices/$work")
        waitFor { narrations.save(work, listOf(0)) }
        soon("the chapter") { states(work).single() == State.Saved }
        soon("word of it") { listener.told == listOf(work) }
        val files = folder.walk().filter { it.isFile }.toList()
        assertThat(files).hasSize(3)
        val older = listOf("He left.", "Mr.", "Holmes came.", "He sat.").map { SavedSentences.nameOf(it) }
        fun before(names: List<String>) {
            folder.walk().filter { it.isFile }.forEach { it.delete() }
            names.forEach { files[0].resolveSibling(it).writeBytes(silence(millis = 100)) }
            listener.server.said.clear()
        }
        before(older)
        soon("the whole chapter") { states(work).single() == State.Saved }
        soon("word of that") { listener.told == listOf(work, work) }
        assertThat(listener.server.said.map { it.second }).containsExactly("Mr. Holmes came.")
        // Nobody asked for the rest of this one.
        before(older.take(1))
        assertThat(states(work).single()).isEqualTo(State.OnServer())
        assertThat(listener.server.said).isEmpty()

        // Once the reader wants no more of it, it isn't begun again.
        before(older)
        listener.server.offline = true
        soon("the try") { states(work).single() is State.Coming }
        waitFor { narrations.stop(work, 0) }
        listener.server.offline = false
        repeat(3) { assertThat(states(work).single()).isEqualTo(State.OnServer()) }
        assertThat(listener.server.said).isEmpty()

        // Without the file of the book it couldn't be heard.
        listener.server.opened = { Opened.Here(file.saved!!) }
        val copy = waitFor { listener.database.books().copies(work) }.single().id
        waitFor { listener.database.books().setSaved(copy, null) }
        before(older)
        repeat(3) { assertThat(states(work).single()).isEqualTo(State.OnServer()) }
        assertThat(listener.server.said).isEmpty()
    }

    @Test
    fun `a lost connection is waited for`() {
        val work = listener.book(listener.chapters())
        assertThat(states(work)).hasSize(3)
        listener.server.offline = true
        waitFor { narrations.save(work, listOf(0)) }
        soon("the try") { states(work).first() == State.Coming(0.0) }
        listener.server.offline = false
        soon("the chapter") { states(work).first() == State.Saved }
    }

    /** Every new look at a book tries once more, so this is one look. */
    private fun fails(work: Long) = waitFor {
        narrations.of(work).first { it!!.chapters.first().state == State.Failed }
    }

    @Test
    fun `a chapter is there once the book is too, or nothing would be heard without a connection`() {
        listener.server.opened = { Opened.Here(listener.chapters().saved!!) }
        val work = listener.book(FoundFile("fb2"))
        assertThat(states(work)).hasSize(3)
        // Taps on what the page shows do no harm while the server is away.
        listener.server.offline = true
        val tries = AtomicInteger()
        listener.server.opened = {
            tries.incrementAndGet()
            throw SourceProblem.Unreachable("home", null)
        }
        waitFor {
            narrations.stop(work, 0)
            narrations.save(work, listOf(0))
        }
        fun savings() = waitFor { listener.database.savings().all().first() }
        soon("the try for the book") { tries.get() > 0 && savings().single().state == SavingState.Waiting }
        listener.server.offline = false
        soon("the sentences") { listener.server.said.size == 5 }
        listener.server.opened = { Opened.Here(listener.chapters().saved!!) }
        soon("the wait for the book") { states(work).first() == State.Waiting }
        assertThat(listener.told).isEmpty()

        val copy = waitFor { listener.database.books().copies(work) }.single()
        assertThat(savings().map { it.copy }).containsExactly(copy.id)
        waitFor { listener.database.savings().update(copy.id, SavingState.Failed, 0) }
        fails(work)
        // The reader stopped it among the downloads.
        waitFor { listener.database.savings().delete(copy.id) }
        fails(work)
        waitFor { narrations.save(work, listOf(0)) }
        soon("the chapter") { states(work).first() == State.Saved }
        soon("word of it") { listener.told == listOf(work) }
        // Without the book it isn't there any more.
        waitFor { listener.database.books().setSaved(copy.id, null) }
        soon("the loss") { states(work).first() == State.OnServer() }
    }

    @Test
    fun `a whole book is made by the server, while the phone only looks on`() {
        val work = listener.book(listener.chapters())
        fun ahead(expected: Narrated.Ahead) = waitFor { narrations.of(work).first { it!!.ahead == expected } }!!
        ahead(Narrated.Ahead.Never)
        val reader = TestReader().also { listener.server.reader = it }
        ahead(Narrated.Ahead.No)
        waitFor { narrations.make(work, atNight = true, bring = false) }
        ahead(Narrated.Ahead.AtNight)
        val asked = reader.asked.single()
        assertThat(asked.title).isEqualTo("Book")
        assertThat(asked.chapters.map { it.title }).containsExactly("Chapter 1", "Chapter 2", "Chapter 3")
        assertThat(asked.chapters[1].sentences).containsAtLeast("Chapter 2", "Sentence 2-2.").inOrder()
        assertThat(asked.chapters[1].paragraphs).containsExactly(1, 1, 1, 1, 1)

        reader.now = Ahead.Progress(Ahead.State.Making, listOf(1.0, 0.5, 0.0))
        assertThat(ahead(Narrated.Ahead.Making).chapters.map { it.state })
            .containsExactly(State.OnServer(1.0), State.OnServer(0.5), State.OnServer()).inOrder()
        assertThat(listener.server.said).isEmpty()
        // What is on the phone, or on its way there, is said first.
        waitFor { narrations.save(work, listOf(0)) }
        soon("the chapter") { of(work)!!.hasSaved && states(work).first() == State.Saved }

        waitFor { narrations.stopMaking(work) }
        assertThat(reader.now.state).isEqualTo(Ahead.State.Stopped)
        waitFor {
            narrations.of(work).first { it!!.ahead == Narrated.Ahead.No && it.chapters[1].state == State.OnServer(0.5) }
        }
        // Another voice hasn't read anything of it.
        val another = of(work)!!.voices[1]
        waitFor { narrations.choose(work, another) }
        assertThat(of(work)!!.hasSaved).isFalse()
    }

    @Test
    fun `how far the server is comes by itself, also after it was away`() {
        val work = listener.book(listener.chapters())
        val reader = TestReader().also { listener.server.reader = it }
        waitFor { narrations.make(work, atNight = false, bring = false) }
        listener.scope.launch {
            narrations.of(work).first { it!!.ahead == Narrated.Ahead.Waiting }
            reader.problem = SourceProblem.Unreachable("home", null)
            delay(4_000)
            reader.now = Ahead.Progress(Ahead.State.Ready, listOf(1.0, 1.0, 1.0))
            reader.problem = null
        }
        waitFor { narrations.of(work).first { it!!.ahead == Narrated.Ahead.Ready } }
        // A server from before this existed.
        reader.problem = SourceProblem.NotFound()
        waitFor { narrations.of(work).first { it!!.ahead == Narrated.Ahead.Never } }
    }

    @Test
    fun `a wish that the server didn't take is told, and what it took is seen`() {
        val work = listener.book(listener.chapters())
        val reader = TestReader().also { listener.server.reader = it }
        val seen = CopyOnWriteArrayList<Narrated.Ahead>()
        listener.scope.launch { narrations.of(work).collect { seen += it!!.ahead } }
        soon("the page") { seen.lastOrNull() == Narrated.Ahead.No }
        assertThat(seen.first()).isEqualTo(Narrated.Ahead.Unknown)
        fun make() = waitFor { runCatching { narrations.make(work, atNight = false, bring = true) }.exceptionOrNull() }
        reader.problem = SourceProblem.Unreachable("home", null)
        assertThat(make()).isInstanceOf(SourceProblem.Unreachable::class.java)
        assertThat(listener.planned).isEmpty()

        reader.problem = null
        reader.losesAnswers = true
        assertThat(make()).isInstanceOf(SourceProblem.Unreachable::class.java)
        soon("the making") { seen.last() == Narrated.Ahead.Waiting }
        // Whoever looks again sees at once what was seen last.
        assertThat(of(work)!!.ahead).isEqualTo(Narrated.Ahead.Waiting)

        // Who has to sign in again isn't asked for again and again.
        reader.problem = SourceProblem.WrongLogin()
        val before = reader.questions.get()
        soon("one more question") { reader.questions.get() > before }
        Thread.sleep(3_500)
        assertThat(reader.questions.get()).isEqualTo(before + 1)
    }

    @Test
    fun `voices that are remembered are told apart from those a server names now`() {
        val work = listener.book(listener.chapters())
        fun said() = waitFor { narrations.of(work).first { it!!.server != Narrated.Server.Asked } }!!
        assertThat(said().server).isEqualTo(Narrated.Server.There)
        listener.server.silent = true
        assertThat(of(work)!!.server).isEqualTo(Narrated.Server.Asked)
        listener.server.silent = false
        listener.server.offline = true
        assertThat(said().server).isEqualTo(Narrated.Server.Away)
        assertThat(said().chapters).hasSize(3)
    }

    @Test
    fun `a server that doesn't answer isn't one without voices`() {
        listener.server.offline = true
        fun english() = waitFor { listener.voices.of("en").first { it.all } }
        assertThat(english().onServer).isEmpty()
        assertThat(english().away).containsExactly("home")
        listener.server.offline = false
        assertThat(english().away).isEmpty()
    }

    @Test
    fun `each voice has its own chapters`() {
        val work = listener.book(listener.chapters())
        waitFor { narrations.save(work, listOf(0)) }
        soon("the chapter") { states(work).first() == State.Saved }
        val another = of(work)!!.voices[1]
        waitFor { narrations.choose(work, another) }
        assertThat(of(work)!!.voice).isEqualTo("dmitry")
        assertThat(states(work).first()).isEqualTo(State.OnServer())
    }

    @Test
    fun `the server reads what only the phone has, but nothing without a text`() {
        assertThat(states(listener.book(listener.chapters(), title = "Mine", source = "phone"))).hasSize(3)
        assertThat(of(listener.book(FoundFile("m4b"), title = "Heard"))).isNull()
        assertThat(of(listener.book(FoundFile("cbz"), title = "Seen"))).isNull()
    }

    @Test
    fun `the phone's own voice waits for no server`() {
        waitFor { listener.voices.choose(Reader.Phone) }
        listener.server.silent = true
        val known = waitFor { listener.voices.of("en").first { it.chosen != null } }
        assertThat(known.all).isFalse()
        assertThat(known.chosen).isInstanceOf(ReadingVoice.OnPhone::class.java)
    }

    @Test
    fun `an online voice is shown, but reads nothing until the reader lets it`() {
        val online = PhoneVoice("en-net", Locale.US, offline = false, quality = 500)
        listener.speech.all = listOf(online)
        waitFor { listener.voices.choose(Reader.Phone) }
        fun known() = waitFor { listener.voices.of("en").first { it.all } }
        assertThat(known().onPhone.single().allowed).isFalse()
        assertThat(known().onPhone.single().hasSample).isFalse()
        assertThat(known().chosenIn(Reader.Phone)).isNull()
        // Not even when it was chosen while that was allowed.
        val own = known().onPhone.single()
        waitFor { listener.voices.choose("en", own) }
        assertThat(known().chosen).isInstanceOf(ReadingVoice.OnServer::class.java)

        waitFor { listener.settings.set(Choices.AiOutside, true) }
        assertThat((known().chosen as ReadingVoice.OnPhone).name).isEqualTo("en-net")
        assertThat(known().chosen!!.hasSample).isTrue()
    }

    @Test
    fun `a voice is chosen for a language, until another reader is for all`() {
        listener.book(listener.chapters())
        fun all(language: String) = waitFor { listener.voices.of(language).first { it.all } }
        assertThat((all("en").chosen as ReadingVoice.OnServer).name).isEqualTo("Анна")
        assertThat(all("en").onPhone.single().name).isEqualTo("en-1")

        val own = all("en").onPhone.single()
        waitFor { listener.voices.choose("en-GB", own) }
        assertThat(all("en").chosen).isInstanceOf(ReadingVoice.OnPhone::class.java)
        assertThat(all("ru").chosen).isInstanceOf(ReadingVoice.OnServer::class.java)

        waitFor { listener.voices.choose(Reader.Server) }
        assertThat(all("en").chosen).isInstanceOf(ReadingVoice.OnServer::class.java)
        waitFor { listener.voices.choose(Reader.Phone) }
        assertThat(all("ru").chosen).isInstanceOf(ReadingVoice.OnPhone::class.java)
    }
}
