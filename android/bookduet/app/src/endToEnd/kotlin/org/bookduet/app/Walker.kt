package org.bookduet.app

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import org.bookduet.nav.To
import org.junit.Assert.fail

/** Looks at the app and taps on it as a reader would. A label is what the drawing says: a text, or an icon in []. */
@Suppress("TooManyFunctions") // One for each thing a reader does.
class Walker(val app: ComposeTestRule, val world: World) {

    /** The drawing the app shows now, for a message when it is the wrong one. */
    fun shown(): Set<String> = Drawing.all.keys.filter { exists(hasTestTag("drawn:$it")) }.toSet()

    fun shows(codes: Collection<String>): Boolean = soon { codes.any { exists(hasTestTag("drawn:$it")) } }

    fun expect(vararg codes: String) = expect(codes.toList())

    fun expect(codes: Collection<String>) {
        if (!shows(codes)) {
            fail("Expected ${codes.joinToString(" or ")}, but the app shows ${shown().ifEmpty { "nothing drawn" }}")
        }
    }

    /** Whether [label] is on [code], after scrolling to it when it must. */
    fun sees(code: String, label: String): Boolean = find(code, has(label)) != null

    /** Every one of [labels] is on [code]. */
    fun see(code: String, vararg labels: String) {
        expect(code)
        labels.forEach { assertWithMessage("$it on $code").that(sees(code, it)).isTrue() }
    }

    fun tap(code: String, label: String, which: SemanticsMatcher = hasClickAction() and isEnabled()) {
        val named = hasText(label) and which
        val alike = listOf(has(label) and which, which and hasAnyDescendant(has(label)))
        soon { (alike + named).any { findNow(code, it) != null } }
        // "Save" is the button of that name before it is a row that says "Saved".
        val target = (listOf(named) + alike).find { findNow(code, it) != null }
            ?: return fail("$code: \"$label\" isn't there, or can't be tapped")
        // It may go just before it is touched. Then nothing was, and it is looked for again.
        var gone: Throwable? = null
        val _ = soon {
            gone = runCatching {
                (atRest(code, target) ?: throw AssertionError("$code: \"$label\" went before it was tapped"))
                    .performClick()
            }.exceptionOrNull()
            gone !is AssertionError
        }
        gone?.let { throw it }
        app.waitForIdle()
    }

    /** Types into the only field on [code]. */
    fun write(code: String, text: String) {
        expect(code)
        find(code, hasSetTextAction())!!.performTextInput(text)
        app.waitForIdle()
    }

    /** Presses [label] for a while. */
    fun hold(code: String, label: String) {
        expect(code)
        find(code, has(label))!!.performTouchInput { longClick() }
        app.waitForIdle()
    }

    /** As [isOn], given time to become [wanted]: what was tapped is written down first. */
    fun isOnSoon(code: String, label: String, wanted: Boolean): Boolean? {
        val _ = soon { isOn(code, label) == wanted }
        return isOn(code, label)
    }

    /** The state of a switch, a tick, a chip or a tab. Null when there is none with this label. */
    fun isOn(code: String, label: String): Boolean? {
        val matcher = (isToggleable() or isSelectable()) and (has(label) or hasAnyDescendant(has(label)))
        val state = find(code, matcher)?.fetchSemanticsNode()?.config ?: return null
        return if (SemanticsProperties.ToggleableState in state) {
            state[SemanticsProperties.ToggleableState] != ToggleableState.Off
        } else {
            state.getOrElse(SemanticsProperties.Selected) { false }
        }
    }

    /** Opens one of the four in the bar. */
    fun tab(name: String) {
        val tab = hasText(name) and isSelectable() and !hasAnyAncestor(isDrawn)
        // At its start the app first asks its database where to begin.
        val _ = soon { app.onAllNodes(tab).fetchSemanticsNodes(false).isNotEmpty() }
        app.onNode(tab).performClick()
        app.waitForIdle()
    }

    fun tabIsOpen(name: String): Boolean = soon {
        app.onAllNodes(hasText(name) and isSelected() and !hasAnyAncestor(isDrawn)).fetchSemanticsNodes(false)
            .isNotEmpty()
    }

    /** Goes where no built screen leads yet, as a tap on a notification does. */
    fun open(place: To) {
        val _ = ApplicationProvider.getApplicationContext<TestDuet>().asked.trySend(place)
        app.waitForIdle()
    }

    /** Finds a node on [code]. What a list hasn't laid out yet is scrolled to. */
    fun find(code: String, matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        var found: SemanticsNodeInteraction? = null
        // What comes late may come further down a list.
        val _ = soon {
            found = inSight(code, matcher)
            found != null
        }
        return found
    }

    private fun findNow(code: String, matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        now(code, matcher)?.let { return it }
        val lists = app.onAllNodes(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("drawn:$code")))
        // Counted anew each time: scrolling a list may bring up another one inside it.
        return generateSequence(0) { it + 1 }.takeWhile { it < lists.fetchSemanticsNodes(false).size }
            .firstNotNullOfOrNull { index ->
                val _ = runCatching { lists[index].performScrollToNode(matcher or hasAnyDescendant(matcher)) }
                // At its start is what it still knows and doesn't show, and perhaps a row that has it further on.
                now(code, matcher) ?: run {
                    val _ = runCatching { lists[index].performScrollToIndex(0) }
                    now(code, matcher)
                }
            }
    }

    /** Scrolling fails for what is in no list, and that is as good. It may also take the row itself out of a list. */
    private fun inSight(code: String, matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        val _ = runCatching { now(code, matcher)?.performScrollTo() }
        app.waitForIdle()
        return findNow(code, matcher)
    }

    /** What comes late may push it away just when it is tapped, or take its place: it is found anew each time. */
    private fun atRest(code: String, matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        var found: SemanticsNodeInteraction? = null
        var before: Rect? = null
        val _ = soon {
            found = inSight(code, matcher)
            // It may just have gone, to come back elsewhere.
            val now = runCatching { found?.fetchSemanticsNode()?.boundsInRoot }.getOrNull()
            (now != null && now == before).also {
                before = now
                if (!it) Thread.sleep(StillMillis)
            }
        }
        return found
    }

    private fun now(code: String, matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        val inside = matcher and hasAnyAncestor(hasTestTag("drawn:$code"))
        return listOf(false, true).firstNotNullOfOrNull { unmerged ->
            val nodes = app.onAllNodes(inside, useUnmergedTree = unmerged)
            nodes.fetchSemanticsNodes(false).indexOfFirst(::isShown).takeIf { it >= 0 }?.let(nodes::get)
        }
    }

    /** Whether [label] is anywhere, on a drawing or not. */
    fun exists(label: String): Boolean = exists(has(label))

    /**
     * The app goes on meanwhile: a [what] that doesn't look at the screen gives it no time of its own. When the app
     * itself fails meanwhile, so does the test.
     */
    fun soon(what: () -> Boolean): Boolean = try {
        app.waitUntil(Patience) {
            app.waitForIdle()
            what()
        }
        true
    } catch (_: ComposeTimeoutException) {
        false
    }

    /** For what sites say: they are asked about one book after the other, with a second between. */
    fun later(what: () -> Boolean): Boolean = (1..AsManyTimes).any { soon(what) }

    private fun exists(matcher: SemanticsMatcher) =
        app.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes(false).any(::isShown)

    /** A list keeps what was scrolled away for a while, and tells of it. */
    private fun isShown(node: SemanticsNode) = node.layoutInfo.isPlaced

    companion object {
        private val isDrawn = SemanticsMatcher("is part of a drawing") {
            it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("drawn:")
        }

        /** GitHub's machines are several times slower than ours, and say so. */
        private val Patience = if (System.getenv("CI") == null) 3_000L else 15_000L

        private const val AsManyTimes = 5
        private const val StillMillis = 50L

        /** What a screen reader says for the icons of the drawings. */
        private val Icons = mapOf(
            "[sort icon]" to "Sort and filter",
            "[more menu]" to "More options",
            "[share icon]" to "Share",
            "[sleep timer]" to "Sleep timer",
            "[pause]" to "Pause",
            "[play]" to "Play",
            "[search]" to "Search",
            "[mini player]" to "Open the player",
            "[my words]" to "In your words"
        )

        fun has(label: String): SemanticsMatcher {
            val said = Icons[label]
            return if (said !=
                null
            ) hasContentDescription(said) else hasText(label, substring = true) or hasContentDescription(label)
        }
    }
}
