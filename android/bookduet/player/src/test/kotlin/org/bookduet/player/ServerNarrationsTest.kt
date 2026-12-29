package org.bookduet.player

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import kotlinx.coroutines.flow.first
import org.bookduet.library.Choices
import org.bookduet.library.ListenChoices.Reader
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.ReadingVoice
import org.bookduet.store.FoundFile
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
    fun `chapters are made and brought one by one`() {
        val work = listener.book(FoundFile("epub"))
        assertThat(of(work)!!.voices.map { it.name }).containsExactly("Анна", "Дмитрий").inOrder()
        assertThat(states(work)).containsExactly(State.OnServer, State.OnServer, State.OnServer)

        listener.server.slow = setOf(2)
        waitFor { narrations.save(work, listOf(1, 2, 3)) }
        soon("the first") { states(work) == listOf(State.Saved, State.Coming(0.4), State.Waiting) }
        assertThat(listener.told).isEmpty()

        waitFor { narrations.stop(work, 2) }
        soon("the third") { states(work) == listOf(State.Saved, State.OnServer, State.Saved) }

        assertThat(listener.awaited.get()).isEqualTo(1)
        soon("word of it") { listener.told == listOf(work) }

        // What is saved stays when the server is away.
        listener.server.offline = true
        assertThat(states(work).first()).isEqualTo(State.Saved)
        waitFor { narrations.remove(work) }
        assertThat(states(work)).containsExactly(State.OnServer, State.OnServer, State.OnServer)
    }

    @Test
    fun `what is remembered is told apart from what the server says now`() {
        val work = listener.book(FoundFile("epub"))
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
        assertThat(english().away).isTrue()
        listener.server.offline = false
        assertThat(english().away).isFalse()
    }

    @Test
    fun `each voice has its own chapters`() {
        val work = listener.book(FoundFile("epub"))
        waitFor { narrations.save(work, listOf(1)) }
        soon("the chapter") { states(work).first() == State.Saved }
        val another = of(work)!!.voices[1]
        waitFor { narrations.choose(work, another) }
        assertThat(of(work)!!.voice).isEqualTo("dmitry")
        assertThat(states(work).first()).isEqualTo(State.OnServer)
    }

    @Test
    fun `a book only the phone has can't be read by the server`() {
        waitFor {
            listener.database.books().add(
                "phone",
                listOf(foundBook("Mine", FoundFile("epub", saved = "/a"))),
                1
            )
        }
        val work = waitFor { listener.database.books().search("Mine").single().id }
        assertThat(of(work)).isNull()
    }

    @Test
    fun `a book the server has only as audio can't be read by its voices`() {
        assertThat(of(listener.book(FoundFile("m4b")))).isNull()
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
        listener.book(FoundFile("epub"))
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
