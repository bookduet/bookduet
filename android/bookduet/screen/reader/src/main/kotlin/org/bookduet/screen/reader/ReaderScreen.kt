package org.bookduet.screen.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.bookduet.library.PageColours
import org.bookduet.nav.Go
import org.bookduet.nav.To
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.current
import org.bookduet.screen.reader.book.endOf
import org.bookduet.screen.reader.look.BottomLine
import org.bookduet.screen.reader.look.Paper
import org.bookduet.screen.reader.look.VolumeKeys
import org.bookduet.screen.reader.look.now
import org.bookduet.screen.reader.look.paper
import org.bookduet.ui.drawn

/** E1, or E3 while listening, and E2, E6 and E17 over it; E8, E14 and E18 are sheets of its own. */
@Composable
internal fun ReaderScreen(model: ReaderModel, work: Long, go: Go) {
    val now by model.now.collectAsStateWithLifecycle()
    val habits by model.habits.collectAsStateWithLifecycle()
    // Asked from the start, so that it is known when the controls or the menu show it.
    model.hearing.collectAsStateWithLifecycle()
    val paper = habits.papers.now().paper()
    val stage = now.stage
    val open = stage == BookNow.Stage.Open
    val listening by model.book.voice.isOn.collectAsStateWithLifecycle()
    LaunchedEffect(model.ended) { if (model.ended) go.instead(To.Finished(work)) }
    val heard by model.book.voice.playing.collectAsStateWithLifecycle()
    LaunchedEffect(heard?.finished) { if (listening && heard?.finished == true) go.instead(To.Finished(work)) }
    LifecycleResumeEffect(model) { onPauseOrDispose { model.book.rest() } }
    KeepScreenOn(open && model.awake)
    Brightness((model.brightness ?: habits.brightness).toFloat())
    // Not with the player below the page: the page would be laid out anew each time.
    PhoneBars(open && (listening || !model.controls), if (model.controls) paperOfApp().dark else paper.dark)
    VolumeKeysTurn(model::volumeKey.takeIf { open && habits.volume != VolumeKeys.Off })
    WaysBack(model)
    Column(Modifier.fillMaxSize().background(paper.ground).drawn(codeOf(model, listening))) {
        if (stage is BookNow.Stage.Failed) {
            FailedToOpen(stage.why, now, go, onTry = model.book::tryAgain)
            return@Column
        }
        Box(Modifier.weight(1f)) {
            PageAndLine(model, now, habits, paper, hasLine = !listening)
            if (!open) CircularProgressIndicator(Modifier.align(Alignment.Center))
            OverPage(model, now, listening, work, go)
        }
        if (listening) Panel(model, work, go)
    }
    ReaderSheets(model, now, work, go)
}

@Composable
private fun BoxScope.OverPage(model: ReaderModel, now: BookNow, listening: Boolean, work: Long, go: Go) {
    val selected = model.selected
    now.wayBack?.takeUnless { model.controls || selected != null }?.let { back ->
        val above = Modifier.align(Alignment.BottomCenter).padding(bottom = if (listening) 8.dp else AboveLine)
        BackTo(now.pageOf(back), model.book::goBack, above)
    }
    AnimatedVisibility(model.controls, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
        ReaderControls(model, now, listening, work, go)
    }
    if (selected != null) SelectedWords(model, selected, go)
}

@Composable
private fun Panel(model: ReaderModel, work: Long, go: Go) {
    val look by model.panel.collectAsStateWithLifecycle()
    PlayingPanel(
        look,
        object : PanelTaps {
            override fun speed() = go.to(To.Speed)
            override fun skip(seconds: Int) = model.skip(seconds)
            override fun playOrPause() = model.playOrPause()
            override fun sleepTimer() = go.to(To.SleepTimer)
            override fun comeBack() = model.book.voice.comeBack()
            override fun chooseVoice() = go.to(To.Narrators(work))
            override fun downloads() = go.to(To.Downloads)
            override fun download() {
                model.saveAudio()
                downloads()
            }
        }
    )
}

/** After a leap. Where to, is said by its [page] when that is known. */
@Composable
internal fun BackTo(page: Int?, onGo: () -> Unit, modifier: Modifier = Modifier) = FilledTonalButton(onGo, modifier) {
    Text(page?.let { stringResource(R.string.back_to_page, it) } ?: stringResource(R.string.back_to_last_place))
}

/** Which drawing the screen is at the moment. */
private fun codeOf(model: ReaderModel, listening: Boolean) = when {
    model.selected != null -> if (model.saidWrong.offered == null) "E6" else "E17"
    model.controls -> "E2"
    listening -> "E3"
    else -> "E1"
}

/** What is over the page goes first. */
@Composable
private fun WaysBack(model: ReaderModel) {
    BackHandler(model.controls) { model.showControls(false) }
    BackHandler(model.selected != null, model::clearSelection)
    BackHandler(model.noteOpen) { model.book.closeNote() }
}

@Composable
private fun paperOfApp(): Paper = PageColours.LikeApp.paper()

@Composable
private fun PageAndLine(model: ReaderModel, now: BookNow, habits: Habits, paper: Paper, hasLine: Boolean) {
    val next = stringResource(R.string.next_page)
    val back = stringResource(R.string.last_page)
    val menu = stringResource(R.string.show_controls)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
        Box(
            Modifier.weight(1f).semantics {
                // The page is read by a screen reader as a document; turning it needs no knowledge of the zones.
                customActions = listOf(
                    CustomAccessibilityAction(next) { model.book.next().let { true } },
                    CustomAccessibilityAction(back) { model.book.back().let { true } },
                    CustomAccessibilityAction(menu) { model.showControls(true).let { true } }
                )
            }
        ) {
            BookPage(model.book, paper, Modifier.fillMaxSize().enlarging(now.pictures))
            if (now.columns == 2 && !now.pictures) {
                VerticalDivider(
                    Modifier.align(Alignment.Center).fillMaxHeight().padding(vertical = 32.dp),
                    color = paper.soft.copy(alpha = DividerAlpha)
                )
            }
        }
        if (hasLine) BottomLine(now, habits, paper)
    }
}

@Composable
private fun BottomLine(now: BookNow, habits: Habits, paper: Paper) {
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 24.dp, vertical = 6.dp)) {
        val (start, end) = bottomLine(now, habits)
        Text(start, Modifier.weight(1f), color = paper.soft, style = MaterialTheme.typography.bodySmall)
        Text(end, color = paper.soft, style = MaterialTheme.typography.bodySmall)
    }
}

private const val DividerAlpha = 0.3f

/** The line at the bottom of the page can still be read under it. */
private val AboveLine = 40.dp

@Composable
private fun bottomLine(now: BookNow, habits: Habits): Pair<String, String> {
    val spot = now.spot ?: return "" to ""
    if (habits.bottom == BottomLine.Nothing) return "" to ""
    val percent = stringResource(R.string.percent, percentOf(spot.end))
    val page = now.page?.let { stringResource(R.string.page_of, it, now.length?.pages ?: 0) }.orEmpty()
    if (habits.bottom == BottomLine.PageAndPercent) return page to percent
    val minutes = now.chapters.current(spot)?.let(now.chapters::endOf)
        ?.let { end -> now.length?.minutes(spot.start, end, habits.speed) }
    return when {
        minutes == null -> page
        minutes < 1 -> stringResource(R.string.chapter_ends)
        else -> stringResource(R.string.left_in_chapter, duration(minutes))
    } to percent
}
