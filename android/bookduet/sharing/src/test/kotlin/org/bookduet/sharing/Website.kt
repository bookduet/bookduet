package org.bookduet.sharing

import org.bookduet.server.BookName
import org.bookduet.server.Opinion
import org.bookduet.server.Opinions
import org.bookduet.server.SharedAs
import org.bookduet.server.SharedBooks
import org.bookduet.server.SharedHistory
import org.bookduet.server.SharedNow
import org.bookduet.server.SharedTaste
import org.bookduet.server.SharedThere
import org.bookduet.sources.SourceProblem

/** Our server as the reader's website changes it. It keeps what it is given, as the real one does. */
internal class Website : SharedThere, SharedBooks {
    var isThere = true
    var reader = "reader"

    /** Thrown instead of an answer to what begins with the key. */
    val problems = mutableMapOf<String, SourceProblem>()

    /** All that was asked but "now". */
    val asked = mutableListOf<String>()

    /** Runs when it was asked for something, before it answers. */
    var meanwhile: suspend (String) -> Unit = {}

    var taste = SharedTaste("", emptyList(), emptyList(), popular = 2)
    var home = emptyList<String>()
    val histories = mutableMapOf<Long, SharedHistory>()
    val removed = mutableListOf<Long>()
    var said = SharedHistory("said", "", buys = false, books = emptyList())
    val opinions = mutableMapOf<String, Opinion>()

    /** The books it knows, by their titles. */
    val keys = mutableMapOf<String, String>()

    /** Books that nobody may give other stars there. */
    val locked = mutableSetOf<String>()

    private var lastId = 0L

    override suspend fun find() = if (isThere) SharedThere.Found("home", this) else null

    private suspend fun asked(what: String) {
        if (what != "now") asked += what
        problems.entries.find { what.startsWith(it.key) }?.let { throw it.value }
        meanwhile(what)
    }

    private fun SharedHistory.answer() = copy(digest = digestOf(books), based = null)

    override suspend fun now(): SharedNow {
        asked("now")
        return SharedNow(
            reader,
            taste,
            histories.map { (id, it) -> SharedNow.History(id, it.format, it.answer().digest!!) },
            removed.toList(),
            said.answer().digest!!,
            digestOf(opinions.values.sortedBy { it.key })
        )
    }

    override suspend fun say(taste: SharedTaste) {
        asked("say")
        this.taste = taste
    }

    override suspend fun history(id: Long?): SharedHistory {
        asked("history $id")
        return (if (id == null) said else histories.getValue(id)).answer()
    }

    override suspend fun keep(id: Long?, history: SharedHistory): SharedAs? {
        asked("keep $id")
        val old = if (id == null) said else histories[id] ?: return null
        if (old.answer().digest != history.based) return null
        if (id == null) said = history else histories[id] = history
        return SharedAs(history.answer().digest!!)
    }

    override suspend fun begin(history: SharedHistory): SharedAs {
        asked("begin")
        return SharedAs(history.answer().digest!!, bring(history))
    }

    fun bring(history: SharedHistory): Long {
        histories[++lastId] = history
        return lastId
    }

    override suspend fun remove(id: Long) {
        asked("remove $id")
        takeOut(id)
    }

    fun takeOut(id: Long) {
        histories -= id
        removed += id
    }

    override suspend fun opinions(of: List<BookName>): Opinions {
        asked("opinions")
        val names = of.map { name -> name.key?.takeIf { it in keys.values } ?: keys[name.title] }
        return Opinions(opinions.values.toList(), names)
    }

    override suspend fun keep(opinions: List<Opinion>): Opinions {
        asked("rate")
        val known = opinions.filter { it.key in keys.values }
        known.forEach { new ->
            val stars = if (new.key in locked) this.opinions[new.key]?.stars else new.stars
            if (stars == null && !new.isOut) this.opinions -= new.key else think(new.key, stars, new.isOut)
        }
        return Opinions(known.map { this.opinions[it.key] ?: Opinion(it.key, isOut = false) })
    }

    /** The reader says it there. */
    fun think(key: String, stars: Double? = null, isOut: Boolean = false) {
        opinions[key] = Opinion(key, isOut, stars, keys.entries.first { it.value == key }.key, Author)
    }

    override suspend fun arranged(home: List<String>) {
        asked("home")
        this.home = home
    }

    companion object {
        /** Of all books, but for those of a history. */
        const val Author = "Leo Tolstoy"
    }
}
