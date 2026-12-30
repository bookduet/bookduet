package org.bookduet.server

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.minutes
import okhttp3.OkHttpClient
import org.bookduet.sources.Sources
import org.bookduet.sources.Web

/** What our server keeps of the reader's history, taste, stars and Home, for the website. */
fun interface SharedThere {
    /** Null without such a server. It isn't asked anything yet. */
    suspend fun find(): Found?

    /** [source] is the one the server was connected as. */
    class Found(val source: String, val books: SharedBooks)
}

/** Each of these may throw a [org.bookduet.sources.SourceProblem]. */
interface SharedBooks {
    suspend fun now(): SharedNow

    suspend fun say(taste: SharedTaste)

    /** Without an [id] what the reader said of single books. */
    suspend fun history(id: Long?): SharedHistory

    /** Null when it was changed there since [SharedHistory.based], or is gone. */
    suspend fun keep(id: Long?, history: SharedHistory): SharedAs?

    suspend fun begin(history: SharedHistory): SharedAs

    suspend fun remove(id: Long)

    suspend fun opinions(of: List<BookName>): Opinions

    suspend fun keep(opinions: List<Opinion>): Opinions

    suspend fun arranged(home: List<String>)
}

@ContributesBinding(AppScope::class)
@Inject
class HttpShared(sources: Sources, http: OkHttpClient) : SharedThere {
    // Tens of thousands of books take a while on both sides.
    private val ours = OurHalf(sources, http.newBuilder().readTimeout(LongEnough).writeTimeout(LongEnough).build())

    override suspend fun find() = ours.find()?.let { (source, web) -> SharedThere.Found(source, HttpSharedBooks(web)) }

    private companion object {
        val LongEnough = 3.minutes
    }
}

private class HttpSharedBooks(private val web: Web) : SharedBooks {
    override suspend fun now(): SharedNow = web.get("shared")

    override suspend fun say(taste: SharedTaste) = web.send("PUT", "taste", taste)

    override suspend fun history(id: Long?): SharedHistory = web.get(pathOf(id))

    override suspend fun keep(id: Long?, history: SharedHistory): SharedAs? {
        val answer = web.ask("PUT", pathOf(id), Web.Json.encodeToString(history))
        return if (answer.code in Changed) null else web.read(answer)
    }

    override suspend fun begin(history: SharedHistory): SharedAs = web.post("shared/histories", history)

    override suspend fun remove(id: Long) {
        val answer = web.ask("DELETE", pathOf(id))
        if (answer.code !in Changed) web.good(answer)
    }

    override suspend fun opinions(of: List<BookName>): Opinions = 
        web.post("shared/opinions", OpinionsAsked(of.map { it.short() }))

    override suspend fun keep(opinions: List<Opinion>): Opinions =
        web.read(web.ask("PUT", "shared/opinions", Web.Json.encodeToString(OpinionsKept(opinions))))

    override suspend fun arranged(home: List<String>) = web.send("PUT", "shared/home", SharedHome(home))

    private fun pathOf(id: Long?) = if (id == null) "shared/said" else "shared/histories/$id"

    private companion object {
        val Changed = setOf(404, 409)
    }
}
