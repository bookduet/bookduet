package org.bookduet.screen.listen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import org.bookduet.library.Narrated
import org.bookduet.library.Narrated.Ahead
import org.bookduet.library.Narrated.State
import org.bookduet.ui.LinkText
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR

/** What is going on with a chapter: with the phone's own part first, then with the server's, which reads ahead. */
private enum class Doing(@DrawableRes val icon: Int) {
    OnPhone(UiR.drawable.ic_check),
    Coming(UiR.drawable.ic_voice),
    ToCome(UiR.drawable.ic_clock),
    Failed(UiR.drawable.ic_download),
    Ready(UiR.drawable.ic_download),
    Making(UiR.drawable.ic_voice),
    ToMake(UiR.drawable.ic_clock),
    AtNight(UiR.drawable.ic_clock),

    /** It is made while one listens. */
    Nothing(UiR.drawable.ic_download)
}

private fun Narrated.doing(chapter: Narrated.Chapter): Doing = when (val state = chapter.state) {
    State.Saved -> Doing.OnPhone
    is State.Coming -> Doing.Coming
    State.Waiting -> Doing.ToCome
    State.Failed -> Doing.Failed
    is State.OnServer -> if (state.made == 1.0) Doing.Ready else unmade(chapter)
}

private fun Narrated.unmade(chapter: Narrated.Chapter) = when (ahead) {
    Ahead.AtNight -> Doing.AtNight
    Ahead.Waiting -> Doing.ToMake
    Ahead.Making -> if (chapter == beingMade()) Doing.Making else Doing.ToMake
    Ahead.Unknown, Ahead.Never, Ahead.No, Ahead.Ready -> Doing.Nothing
}

/** The server makes one after the other. A chapter on its way to the phone hides whether the server is still at it. */
private fun Narrated.beingMade(): Narrated.Chapter? {
    val begun = chapters.find { it.state.made() < 1.0 && it.state is State.OnServer }?.takeIf { it.state.made() > 0.0 }
    return begun ?: chapters.find { it.isUnmade }
}

private val Narrated.Chapter.isUnmade get() = when (val state = state) {
    is State.OnServer -> state.made < 1.0
    is State.Coming, State.Waiting -> true
    State.Saved, State.Failed -> false
}

internal val Narrated.isBeingMade get() = ahead == Ahead.Making || ahead == Ahead.Waiting || ahead == Ahead.AtNight

@Composable
internal fun ChapterRow(narrated: Narrated, chapter: Narrated.Chapter, isPlaying: Boolean, taps: AiVoiceTaps) {
    val doing = narrated.doing(chapter)
    val isOff = narrated.onlySaved && doing != Doing.OnPhone && !isPlaying
    PlainRow(
        chapter.title ?: stringResource(R.string.chapter_number, chapter.number + 1),
        Modifier.clickable(enabled = !isOff, role = Role.Button, onClick = { taps.chapter(chapter) }),
        text = if (isPlaying) stringResource(R.string.playing) else text(doing, chapter),
        icon = if (isPlaying) UiR.drawable.ic_pause else doing.icon,
        enabled = !isOff
    ) {
        when (doing) {
            Doing.Coming, Doing.ToCome -> LinkText(stringResource(R.string.stop), { taps.stop(chapter.number) })
            Doing.Ready, Doing.Nothing, Doing.Failed -> if (!isOff) {
                LinkText(stringResource(R.string.save), { taps.save(listOf(chapter.number)) })
            }
            // One stops the book as a whole.
            Doing.OnPhone, Doing.Making, Doing.ToMake, Doing.AtNight -> Unit
        }
    }
}

@Composable
private fun text(doing: Doing, chapter: Narrated.Chapter): String? {
    val length = chapter.minutes?.let { lengthText(it) }
    return when (doing) {
        Doing.OnPhone -> length?.let { stringResource(R.string.on_phone_length, it) }
        Doing.Ready -> stringResource(R.string.ready_on_server)
        Doing.Coming, Doing.Making -> stringResource(R.string.being_made, (chapter.state.made() * Percent).toInt())
        Doing.ToCome, Doing.ToMake -> stringResource(R.string.waiting)
        Doing.AtNight -> stringResource(R.string.waiting_night)
        Doing.Failed -> stringResource(R.string.not_saved)
        Doing.Nothing -> length
    }
}

private fun State.made(): Double = when (this) {
    is State.OnServer -> made
    is State.Coming -> made
    else -> 0.0
}

private const val Percent = 100
