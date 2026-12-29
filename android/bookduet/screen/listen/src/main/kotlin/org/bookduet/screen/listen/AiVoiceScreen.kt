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
import org.bookduet.library.Narrated.Ahead
import org.bookduet.library.Narrated.State
import org.bookduet.library.ReadingVoice
import org.bookduet.ui.Heading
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
    fun make()
    fun stopMaking()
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
        RadioRow(voice.name, chosen, { taps.voice(voice) }, text = voice.about) {
            Hear(voice.hasSample) { taps.hear(voice) }
        }
    }
    item { Heading(stringResource(R.string.chapters)) }
    items(narrated.chapters.size, { narrated.chapters[it].number }) { index ->
        val chapter = narrated.chapters[index]
        ChapterRow(narrated, chapter, isPlaying = chapter.number == playing, taps)
    }
    if (narrated.hasSaved) {
        item {
            PlainRow(
                stringResource(R.string.remove_saved),
                Modifier.clickable(role = Role.Button, onClick = taps::removeAll),
                // The voices of other services keep nothing.
                if (narrated.ahead == Ahead.Never) null else stringResource(R.string.stays_on_server),
                UiR.drawable.ic_close
            )
        }
    }
}

@Composable
private fun Actions(narrated: Narrated, taps: AiVoiceTaps) {
    MainButton(stringResource(R.string.listen_now), taps::listen, enabled = narrated.allSaved || !narrated.onlySaved)
    val isThere = !narrated.onlySaved
    val rest = narrated.chapters.filter { it.state is State.OnServer || it.state == State.Failed }
    when {
        narrated.allSaved -> Unit
        narrated.isBeingMade -> SoftButton(stringResource(R.string.stop_making), taps::stopMaking, enabled = isThere)
        narrated.ahead == Ahead.Unknown || narrated.ahead == Ahead.No ->
            SoftButton(
                stringResource(R.string.make_whole),
                taps::make,
                enabled = isThere && narrated.ahead == Ahead.No
            )
        else -> SoftButton(
            stringResource(R.string.save_whole),
            { taps.save(rest.map { it.number }) },
            enabled = rest.isNotEmpty() && isThere
        )
    }
}
