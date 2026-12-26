package org.bookduet.player

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.bookduet.library.Here
import org.bookduet.library.Playing
import org.bookduet.library.Voice
import org.bookduet.store.FoundFile
import org.bookduet.store.PlaceKind
import org.junit.After

/** A player, and what a reader does with it. */
abstract class PlayerSteps {
    internal val listener = Listener()
    internal val player = listener.player
    protected val now get() = checkNotNull(listener.now)

    @After
    fun close() = listener.close()

    protected fun play(work: Long, voice: Voice? = null, atMillis: Long? = null) {
        player.play(work, voice, atMillis)
        soon("the book") { listener.now?.work == work && now.ofMillis != null }
        soon("the sound") {
            if (!player.deck.player.isPlaying) listener.hear(20)
            player.deck.player.isPlaying
        }
    }

    protected fun pause(work: Long, kind: PlaceKind = PlaceKind.Audio) = player.pause().let {
        soon("the place") { listener.place(work, kind)?.seenAt == listener.clock.millis() }
        checkNotNull(listener.place(work, kind))
    }

    /** The reader reads on by eye, a moment later. */
    protected fun read(work: Long, fraction: Double, at: String) {
        listener.clock.now += 1_000
        waitFor { listener.progress.at(Here(work, PlaceKind.Text, fraction, at)) }
    }

    /** The sentence a voice starts with. With no sound to come out, it may be further a moment later. */
    protected fun startOf(work: Long) = told { play(work) }.firstNotNullOf { it?.sentence }

    protected fun saidOf(work: Long) = checkNotNull(listener.place(work, PlaceKind.Text)).at

    /** Everything that is told of the player while [what] goes on. */
    protected fun told(what: () -> Unit): List<Playing?> {
        val all = mutableListOf<Playing?>()
        val watching = CoroutineScope(Dispatchers.Main.immediate).launch { player.now.collect { all += it } }
        what()
        watching.cancel()
        return all
    }

    protected val part get() = now.atMillis.toDouble() / now.ofMillis!!

    protected fun words(count: Int) = List(count) { "Word $it." }

    protected fun text(sentences: List<String>): FoundFile {
        val file = File(listener.context.cacheDir, "text.fb2")
        val half = sentences.chunked(sentences.size / 2) { part ->
            part.joinToString("", "<section>", "</section>") { "<p>$it</p>" }
        }
        file.writeText("<FictionBook><body>${half.joinToString("")}</body></FictionBook>")
        return FoundFile("fb2", saved = file.path)
    }
}
