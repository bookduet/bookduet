package org.bookduet.app

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.bookduet.nav.arrivingAt
import org.junit.After
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule

/**
 * Compares the app with one drawing, element by element: every text, switch, choice, field and cover is there, and
 * everything that can be tapped does what the drawing says. Each tap starts the app anew.
 *
 * What a drawing can't say is in its [Area].
 */
abstract class Checks {

    @get:Rule(order = 0)
    val nothingWaits = NothingWaits()

    @get:Rule(order = 1)
    val app = createEmptyComposeRule()

    protected val problems = mutableListOf<String>()

    private var running = false

    @After
    fun close() {
        if (!running) return
        World.now.close()
        running = false
    }

    protected fun drawing(code: String) {
        assumeTrue("$code isn't built yet", Area.isBuilt(code))
        val drawing = Area.drawing(code)
        assumeTrue("Only a phone can draw a page", !drawing.page || OnPhone)
        inApp(code) { looks(drawing, it) }
        // When there is no way to it, every tap on it would fail for the same reason.
        if (problems.any { it.startsWith("Expected") }) fail(problems.first())
        drawing.taps.forEach { tap -> inApp(code) { taps(drawing, tap, it) } }
        if (drawing.back) inApp(code) { back(drawing, it) }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", "$code ${drawing.title}\n"))
    }

    /** What no drawing can ask for: starts at [code], in the world of its way with [more] in it. */
    protected fun walk(code: String, vararg more: World.Part, check: Walker.() -> Unit) {
        inApp(code, *more) { it.check() }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    /**
     * Runs [check] on [code] in a new app in a new world, with [more] in it. What goes wrong is collected in
     * [problems], so that one run tells all.
     */
    protected fun inApp(code: String, vararg more: World.Part, check: (Walker) -> Unit) {
        try {
            val ways = Area.wayTo(code)
            World.now = World().with(ways.flatMap { (_, way) -> way.world } + more)
            running = true
            val context = ApplicationProvider.getApplicationContext<Context>()
            val start = ways.first().second.place?.let(context::arrivingAt) ?: Intent(context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(start).use {
                val walker = Walker(app, World.now)
                ways.forEach { (there, way) ->
                    way.walk(walker)
                    walker.expect(there)
                }
                check(walker)
            }
        } catch (problem: AssertionError) {
            problems += problem.message.orEmpty().lineSequence().take(2).joinToString(" ")
        } finally {
            close()
        }
    }

    private fun looks(drawing: Drawing, app: Walker) = with(drawing) {
        fun missing(what: String) = problems.add("$code: $what isn't there")
        texts.map {
            Area.shown(
                code,
                it
            )
        }.filterNotNull().filterNot { app.sees(code, it) }.forEach { missing("\"$it\"") }
        covers.filterNot { app.sees(code, it) }.forEach { missing("the cover of $it") }
        fields.filterNot { app.sees(code, it) }.forEach { missing("the field $it") }
        (switches + choices).forEach { drawn ->
            val label = Area.shown(code, drawn.label) ?: return@forEach
            when (app.isOn(code, label)) {
                null -> missing("the choice \"$label\"")
                drawn.on -> Unit
                else -> problems.add(
                    "$code: \"$label\" is ${if (drawn.on) "off" else "on"}, the drawing has it the other way"
                )
            }
        }
        if (tab != null && !app.tabIsOpen(tab)) problems.add("$code: $tab isn't open in the bar")
        Unit
    }

    private fun taps(drawing: Drawing, tap: Drawing.Tap, app: Walker) {
        val code = drawing.code
        val label = Area.shown(code, tap.label) ?: return
        val effect = Area.effect(code, tap.label)
        val before = effect?.before?.invoke(app)
        app.tap(code, label)
        when (tap.leads) {
            "screen" -> arrives(code, tap, app)
            "browser" -> {
                if (!app.soon { app.world.phone.opened.isNotEmpty() }) fail("$code: \"$label\" opened no browser")
                if (tap.to.isNotEmpty()) arrives(code, tap, app)
            }
            "android" -> {
                if (!app.soon { app.world.phone.asked.isNotEmpty() }) fail("$code: \"$label\" asked Android nothing")
                if (tap.to.isNotEmpty()) arrives(code, tap, app)
            }
            "undo" -> app.expect("C12")
        }
        if (effect == null) {
            if (tap.leads == "here" || tap.leads == "undo") fail("$code: its area doesn't say what \"$label\" does")
        } else if (!app.soon { effect.after(app, before) }) {
            fail("$code: \"$label\" didn't ${effect.does}")
        }
    }

    /** While a screen isn't built, a tap that leads to it only has to leave, or open a sheet over what was there. */
    private fun arrives(code: String, tap: Drawing.Tap, app: Walker) {
        val built = tap.to.filter(Area::isBuilt)
        if (built.isNotEmpty()) return app.expect(built)
        if (!app.soon { code !in app.shown() || app.showsUnbuilt() || app.shown().any { it in tap.to } }) {
            fail("$code: \"${tap.label}\" leads nowhere")
        }
    }

    private fun back(drawing: Drawing, app: Walker) {
        val label = if (app.sees(drawing.code, "Back")) "Back" else "Close"
        // The arrow or the cross, not a text of that name: the tap zones have a "Back" too.
        val icon = hasContentDescription(label) and hasClickAction()
        if (app.find(drawing.code, icon) == null) app.tap(drawing.code, label) else app.tap(drawing.code, label, icon)
        if (!app.soon { drawing.code !in app.shown() }) fail("${drawing.code}: \"$label\" doesn't leave it")
    }

    companion object {
        val OnPhone = System.getProperty("java.vm.name").orEmpty().contains("Dalvik")
    }
}
