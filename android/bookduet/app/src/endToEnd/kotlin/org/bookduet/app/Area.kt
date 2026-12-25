package org.bookduet.app

/**
 * What the drawings of one letter can't say themselves: how to get there, what a tap changes when it leads nowhere,
 * and where the app is right to differ. Each area has its own file.
 */
abstract class Area(val letter: Char) {
    private val ways = mutableMapOf<String, Way>()
    private val effects = mutableMapOf<String, Effect>()
    private val differences = mutableMapOf<String, Difference>()

    /** The drawings no code exists for yet. A step of the plan is done when its areas have none. */
    open val notBuilt: String = ""

    /** [code] is what the app shows after [walk], started in a world with [parts]. */
    protected fun at(code: String, vararg parts: World.Part, walk: Walker.() -> Unit) {
        ways[code] = Way(null, parts.toList(), walk)
    }

    /** [code] is what the drawing [from] leads to when [labels] are tapped, one after the other. */
    protected fun from(from: String, code: String, vararg labels: String, parts: List<World.Part> = emptyList()) {
        ways[code] = Way(from, parts) { labels.forEach { tap(shown().single(), it) } }
    }

    /** Like the other, for a way that takes more than taps on labels. */
    protected fun walkFrom(from: String, code: String, vararg parts: World.Part, walk: Walker.() -> Unit) {
        ways[code] = Way(from, parts.toList(), walk)
    }

    /** A tap on [label] in [code] [does] something: [after] tells whether it did. [before] is looked at first. */
    protected fun tapping(
        code: String,
        label: String,
        does: String,
        before: Walker.() -> Any? = { null },
        after: Walker.(Any?) -> Boolean
    ) {
        effects["$code $label"] = Effect(does, before, after)
    }

    /**
     * The app rightly shows [app] where the drawing [code] has [drawn], or nothing when [app] is null. The reason is
     * for who reads this: a difference without a good one is a mistake in the app, or in the drawing.
     */
    protected fun differs(code: String, drawn: String, app: String?, @Suppress("UNUSED_PARAMETER") because: String) {
        differences["$code $drawn"] = Difference(app)
    }

    class Way(val from: String?, val world: List<World.Part>, val walk: Walker.() -> Unit)

    class Effect(val does: String, val before: Walker.() -> Any?, val after: Walker.(Any?) -> Boolean)

    private class Difference(val app: String?)

    companion object {
        private val all = listOf(
            StartArea, LibraryArea, DiscoverArea, BookArea, ReadingArea, StatsArea, TasteArea, SettingsArea, SourcesArea
        ).associateBy { it.letter }

        fun of(code: String): Area = all.getValue(code.first())

        fun isBuilt(code: String) = code !in of(code).notBuilt.split(' ', '\n')

        /** The ways to [code], the first one from the start of the app. */
        fun wayTo(code: String): List<Pair<String, Way>> {
            val way = of(code).ways[code] ?: throw AssertionError("$code: its area doesn't say how to get there")
            return (way.from?.let(::wayTo) ?: emptyList()) + (code to way)
        }

        fun effect(code: String, label: String): Effect? = of(code).effects["$code $label"]

        /** What the app shows for a text of the drawing; null when it rightly doesn't show it. */
        fun shown(code: String, drawn: String): String? {
            val difference = of(code).differences["$code $drawn"] ?: return drawn
            return difference.app
        }
    }
}
