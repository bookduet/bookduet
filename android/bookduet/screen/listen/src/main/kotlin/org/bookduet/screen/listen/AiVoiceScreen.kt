package org.bookduet.screen.listen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.State
import org.bookduet.library.ReadingVoice
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.RadioRow
import org.bookduet.ui.Side
import org.bookduet.ui.SoftButton
import org.bookduet.ui.SoftText

/** [narrated] is null while it is looked up, or when there is a [problem]. [playing] is the number of a chapter. */
data class AiVoiceLook(
    val title: String,
    val narrated: Narrated? = null,
    val problem: Problem? = null,
    val playing: Int? = null,
    /** Of the book. */
    val language: String = ""
) {
    enum class Problem { NoVoice, Away }
}

interface AiVoiceTaps {
    fun back()
    fun voice(voice: ReadingVoice.OnServer)
    fun hear(voice: ReadingVoice.OnServer)

    /** Plays a chapter, or stops playing it. */
    fun chapter(chapter: Narrated.Chapter)
    fun save(chapters: List<Int>)
    fun stop(chapter: Int)
    fun removeAll()
    fun listen()
}

@Composable
fun AiVoiceScreen(look: AiVoiceLook, taps: AiVoiceTaps) {
    val narrated = look.narrated
    val bottom: (@Composable ColumnScope.() -> Unit)? = if (narrated == null) null else ({ Actions(narrated, taps) })
    Page("D8", stringResource(R.string.ai_voice), taps::back, bottom = bottom) {
        item { SoftText(look.title, Modifier.padding(horizontal = Side)) }
        when (look.problem) {
            AiVoiceLook.Problem.NoVoice -> item { Note(stringResource(R.string.no_server_voice)) }
            AiVoiceLook.Problem.Away -> item { Note(stringResource(R.string.server_away)) }
            null -> when (narrated?.server) {
                Narrated.Server.Away -> item { Note(stringResource(R.string.server_away)) }
                Narrated.Server.Gone -> item { Note(stringResource(R.string.ai_no_text)) }
                else -> Unit
            }
        }
        if (narrated != null) parts(narrated, look.playing, taps)
    }
}

private fun LazyListScope.parts(narrated: Narrated, playing: Int?, taps: AiVoiceTaps) {
    item { Heading(stringResource(R.string.voice)) }
    items(narrated.voices.size) { index ->
        val voice = narrated.voices[index]
        val chosen = voice.source == narrated.source && voice.voice == narrated.voice
        RadioRow(voice.name, chosen, { taps.voice(voice) }) { Hear(voice.hasSample) { taps.hear(voice) } }
    }
    item { Heading(stringResource(R.string.save_offline)) }
    items(narrated.chapters.size, { narrated.chapters[it].number }) { index ->
        val chapter = narrated.chapters[index]
        val isPlaying = chapter.number == playing
        val isOff = narrated.onlySaved && chapter.state != State.Saved && !isPlaying
        ChapterRow(chapter, isPlaying, isOff, taps)
    }
}

@Composable
private fun ChapterRow(chapter: Narrated.Chapter, playing: Boolean, isOff: Boolean, taps: AiVoiceTaps) {
    val state = chapter.state
    PlainRow(
        chapter.title,
        Modifier.clickable(enabled = !isOff, role = Role.Button, onClick = { taps.chapter(chapter) }),
        text = if (playing) stringResource(R.string.playing) else stateText(chapter),
        icon = when {
            playing -> UiR.drawable.ic_pause
            state == State.Saved -> UiR.drawable.ic_check
            state is State.Coming -> UiR.drawable.ic_voice
            state == State.Waiting -> UiR.drawable.ic_clock
            else -> UiR.drawable.ic_download
        },
        enabled = !isOff
    ) {
        when (state) {
            State.Saved -> Unit
            is State.Coming, State.Waiting -> LinkText(stringResource(R.string.stop), { taps.stop(chapter.number) })
            State.OnServer, State.Failed -> if (!isOff) {
                LinkText(stringResource(R.string.save), { taps.save(listOf(chapter.number)) })
            }
        }
    }
}

@Composable
private fun stateText(chapter: Narrated.Chapter): String? = when (val state = chapter.state) {
    State.OnServer -> chapter.minutes?.let { lengthText(it) }
    State.Waiting -> stringResource(R.string.waiting)
    is State.Coming -> stringResource(R.string.being_made, (state.made * Percent).toInt())
    State.Saved -> stringResource(R.string.saved)
    State.Failed -> stringResource(R.string.not_saved)
}

@Composable
private fun Actions(narrated: Narrated, taps: AiVoiceTaps) {
    MainButton(stringResource(R.string.listen_now), taps::listen, enabled = narrated.allSaved || !narrated.onlySaved)
    if (narrated.allSaved) {
        SoftButton(stringResource(R.string.remove_saved), taps::removeAll)
    } else {
        val rest = narrated.chapters.filter { it.state == State.OnServer || it.state == State.Failed }
        SoftButton(
            stringResource(R.string.save_whole),
            { taps.save(rest.map { it.number }) },
            enabled = rest.isNotEmpty() && !narrated.onlySaved
        )
    }
}

private const val Percent = 100
