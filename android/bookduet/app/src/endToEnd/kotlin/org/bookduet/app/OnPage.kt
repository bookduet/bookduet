@file:Suppress("TooManyFunctions") // One for each thing a reader does.

package org.bookduet.app

import android.app.Activity
import android.content.ClipboardManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.work
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.json.JSONArray
import org.junit.Assert.fail

// What a reader does on the page of a book, where no semantics tell what is where: with real touches.

/** Asks the world something, such as what the app has put into the database. */
fun <T> Walker.now(what: suspend World.() -> T): T = runBlocking { world.what() }

/** Whether the reader is on [page] of [title] by now. */
fun Walker.isOnPage(title: String, page: Int): Boolean = isAt(title, PlaceKind.Text) { it.page == page }

/** Whether the recording of [title] is heard, from [millis] or a little later. */
fun Walker.isHeard(title: String, millis: Int): Boolean =
    isAt(title, PlaceKind.Audio) { it.at.toInt() - millis in 0..AWhile }

private fun Walker.isAt(title: String, kind: PlaceKind, where: (Place) -> Boolean) = now {
    database.places().of(work(title)).first().any { it.device == Place.ThisDevice && it.kind == kind && where(it) }
}

/** Writes [text] into the field of the screen. */
fun Walker.type(text: String) {
    app.onNode(hasSetTextAction()).performTextInput(text)
    app.waitForIdle()
}

fun Walker.isBeingWritten(): Boolean = soon {
    app.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes(false).isNotEmpty()
}

fun copied(): String? = onMain {
    resumed()?.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text?.toString()
}

fun hasPhoneBars(): Boolean = onMain {
    resumed()?.window?.decorView?.rootWindowInsets?.isVisible(WindowInsets.Type.systemBars()) == true
}

/** Taps the page at a part of its width and height. */
fun Walker.tapPage(x: Float, y: Float) {
    val page = page() ?: return fail("There is no page")
    touch(page.x(x), page.y(y), TapMillis)
    app.waitForIdle()
}

/** Taps [text], the first one that is in a [within]. */
fun Walker.tapText(text: String, within: String = "*") {
    val page = page() ?: return fail("There is no page")
    val at = page.place(text, within) ?: return fail("\"$text\" isn't on the page")
    touch(page.left + at.first * page.density, page.top + at.second * page.density, TapMillis)
    app.waitForIdle()
}

/** Holds a finger on [word] until it is selected. An emulated page has to be told its [place], if that matters. */
fun Walker.holdWord(word: String, place: String? = null) {
    if (!Checks.OnPhone) {
        if (!soon { world.paperPage != null }) fail("There is no page, only ${shown()}")
        return world.paperPage?.hold(word, place) ?: Unit
    }
    val page = page() ?: return fail("There is no page")
    val at = page.place(word) ?: return fail("\"$word\" isn't on the page")
    touch(page.left + at.first * page.density, page.top + at.second * page.density, HoldMillis)
    app.waitForIdle()
}

/** The text on the page, as the page itself has it. */
fun Walker.ask(script: String): String = page()?.ask(script).orEmpty()

/** Turns the page, and waits until the place in the database has moved with it. */
fun Walker.turn(work: Long): Place {
    val before = now { placeOf(work) }
    tapPage(x = 0.9f, y = 0.5f)
    if (!soon { now { placeOf(work) }?.at != before?.at }) fail("The page didn't turn")
    return checkNotNull(now { placeOf(work) })
}

suspend fun World.placeOf(work: Long): Place? =
    database.places().of(work).first().find { it.device == Place.ThisDevice && it.kind == PlaceKind.Text }

private const val ArrivalMillis = 600L
private const val TapMillis = 60L
private const val HoldMillis = 900L

/** The web view as it is on the screen, in pixels. */
private class Shown(val web: WebView, val left: Int, val top: Int, val width: Int, val height: Int) {
    val density = web.resources.displayMetrics.density

    fun x(part: Float) = left + width * part

    fun y(part: Float) = top + height * part

    fun ask(script: String): String {
        val done = CountDownLatch(1)
        var answer = ""
        onMain {
            web.evaluateJavascript(script) {
                answer = it
                done.countDown()
            }
        }
        done.await(AnswerSeconds, TimeUnit.SECONDS)
        return answer
    }

    /** The middle of [word], in the page's own pixels. */
    fun place(word: String, within: String = "*"): Pair<Float, Float>? {
        val answer =
            JSONArray(
                ask("[$Find]".replace("WORD", word).replace("WITHIN", within)).ifEmpty { "[null]" }
            ).optJSONArray(0)
                ?: return null
        return answer.getDouble(0).toFloat() to answer.getDouble(1).toFloat()
    }

    companion object {
        const val AnswerSeconds = 5L
        const val Find = """(() => {
            const { doc } = document.getElementById('view').renderer.getContents()[0]
            const frame = doc.defaultView.frameElement.getBoundingClientRect()
            const walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_TEXT)
            while (walker.nextNode()) {
                const at = walker.currentNode.data.indexOf('WORD')
                if (at < 0 || !walker.currentNode.parentElement.closest('WITHIN')) continue
                const range = doc.createRange()
                range.setStart(walker.currentNode, at)
                range.setEnd(walker.currentNode, at + 'WORD'.length)
                const box = range.getClientRects()[0]
                return [frame.left + box.left + box.width / 2, frame.top + box.top + box.height / 2]
            }
            return null
        })()"""
    }
}

private fun resumed(): Activity? =
    ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()

private fun <T> onMain(what: () -> T): T {
    var answer: Result<T>? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync { answer = runCatching(what) }
    return checkNotNull(answer).getOrThrow()
}

private fun Walker.page(): Shown? {
    // Until Android has handed it the screen, a finger touches what was there before.
    soon { onMain { resumed()?.hasWindowFocus() == true } }
    SystemClock.sleep(ArrivalMillis)
    return onMain {
        resumed()?.let { webIn(it.window.decorView) }?.let { web ->
            val at = IntArray(2).also(web::getLocationOnScreen)
            Shown(web, at[0], at[1], web.width, web.height)
        }
    }
}

private fun webIn(view: View): WebView? = view as? WebView
    ?: (view as? ViewGroup)?.let { group ->
        (0 until group.childCount).firstNotNullOfOrNull {
            webIn(group.getChildAt(it))
        }
    }

private fun touch(x: Float, y: Float, millis: Long) {
    val phone = InstrumentationRegistry.getInstrumentation().uiAutomation
    val down = SystemClock.uptimeMillis()
    phone.injectInputEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0), true)
    SystemClock.sleep(millis)
    phone.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0), true)
}

/** How long the voice may have gone on since it began, in milliseconds. */
private const val AWhile = 9_000
